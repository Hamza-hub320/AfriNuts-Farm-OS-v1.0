// Reconcile legacy Plant verdicts through the same QC planner used by the trigger.
const {FieldPath}=require('firebase-admin/firestore');
const D=require('./domain');
const PAGE_SIZE=25;
async function repairKernelQc(db, applyQc) {
  const {randomUUID}=require('node:crypto');
  const stats={scanned:0,repaired:0,errors:0};
  // listDocuments also includes farms that only have subcollections.
  for(const farm of await db.collection('farms').listDocuments()) {
    const state=farm.collection('_maintenance').doc('kernelQcRepair');
    const lease=randomUUID();
    const cursor=await db.runTransaction(async tx=>{
      const snap=await tx.get(state),s=snap.data()||{};
      if(Number(s.leaseUntil||0)>Date.now())return null;
      tx.set(state,{lease,leaseUntil:Date.now()+120000},{merge:true});
      return s.cursor||'';
    });
    if(cursor===null)continue;
    let next='';
    try {
      let query=farm.collection('rcn_quality_batches').where('kernelQcVerdict','in',['PASS','FAIL'])
        .orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
      if(cursor)query=query.startAfter(cursor);
      const page=await query.get();
      next=page.size===PAGE_SIZE?page.docs[page.size-1].id:'';
      for(const doc of page.docs){
        const b=doc.data();stats.scanned++;
        try {
          if(b.productType!=='RCN'||!b.id||!b.kernelQcDate||D.cancelled(b))continue;
          const events=farm.collection('warehouse_notification_events');
          const existing=await events.where('batchId','==',b.id).get();
          const trigger='kernel:'+b.kernelQcDate+':'+b.kernelQcVerdict;
          // A completed event also prevents replay of this verdict.
          if(existing.docs.some(d=>{const e=d.data();return e.type==='PUTAWAY' &&
            (e.trigger===trigger || (e.state==='OPEN' && String(e.trigger).startsWith('kernel:')));}))continue;
          const target=b.kernelQcVerdict==='PASS'?'FINISHED':'HELD';
          const occupied=await farm.collection('warehouse_locations').where('currentBatchId','==',b.id).get();
          if(occupied.docs.some(d=>[target,'DISPATCH'].includes(d.data().zone)))continue;
          if(b.locationCode){
            const loc=await farm.collection('warehouse_locations').doc(b.locationCode).get();
            if(loc.exists && [target,'DISPATCH'].includes(loc.data().zone))continue;
          }
          const moves=await farm.collection('location_moves').where('batchId','==',b.id).get();
          if(moves.docs.some(d=>{const m=d.data();return /^DSP-/i.test(m.fromCode||'') && !m.toCode
            || /^disposal exit/i.test(m.reason||'');}))continue;
          // Avoid recreating the whole lot if a recorded part already reached the target.
          const tracked=await farm.collection('warehouse_parts').where('batchId','==',b.id).get();
          let alreadyPlaced=false;
          for(const part of tracked.docs){
            if(!part.data().confirmed)continue;
            const loc=await farm.collection('warehouse_locations').doc(part.data().code).get();
            if(loc.exists && [target,'DISPATCH'].includes(loc.data().zone)){alreadyPlaced=true;break;}
          }
          if(alreadyPlaced)continue;
          await applyQc(farm,b,'KERNEL');
          const created=await events.doc(D.key(trigger,String(b.id),1)).get();
          if(created.exists)stats.repaired++;
        }catch(err){stats.errors++;console.error('Kernel QC repair failed',farm.id,doc.id,err.message);}
      }
    } finally {
      await db.runTransaction(async tx=>{
        const s=await tx.get(state);
        if(s.exists && s.data().lease===lease)tx.set(state,{cursor:next,lease:'',leaseUntil:0});
      });
    }
  }
  return stats;
}
module.exports={repairKernelQc};

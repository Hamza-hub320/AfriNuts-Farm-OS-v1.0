// Revisit accepted offers that predate the lot-reference lookup correction.
const {FieldPath}=require('firebase-admin/firestore');
const D=require('./domain');
const {dispatchReservations,dispatchEligible}=require('./dispatch-bins');
const PAGE_SIZE=25;
async function repairDispatch(db, resolveBatch, dispatch) {
  const {randomUUID}=require('node:crypto');
  const stats={scanned:0,repaired:0,errors:0};
  for(const farm of await db.collection('farms').listDocuments()) {
    const state=farm.collection('_maintenance').doc('dispatchRepair');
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
      let query=farm.collection('sale_offers').where('status','==','ACCEPTED')
        .orderBy(FieldPath.documentId()).limit(PAGE_SIZE);
      if(cursor)query=query.startAfter(cursor);
      const page=await query.get();
      next=page.size===PAGE_SIZE?page.docs[page.size-1].id:'';
      const buyers=new Set(), candidates=[];
      const locations=(await farm.collection('warehouse_locations').get()).docs
        .map(d=>({...d.data(),code:d.data().code||d.id}));
      const reserved=await dispatchReservations(db,farm,locations,true);
      const open=await farm.collection('warehouse_notification_events').where('state','==','OPEN').get();
      const directed=new Map(open.docs.filter(d=>d.data().type==='DISPATCH' && !d.data().blocked && d.data().to)
        .map(d=>[d.id,d.data().to]));
      for(const doc of page.docs) {
        stats.scanned++;
        const offer=doc.data();
        if(!offer.buyerId)continue;
        const buyer=await farm.collection('buyers').doc(String(offer.buyerId)).get();
        const approved=buyer.exists?D.approvedIds(buyer.data()):new Set();
        for(const ref of offer.batchIds||[]) {
          if(!approved.has(String(ref)))continue;
          const batch=await resolveBatch(farm,String(ref));
          if(!batch || D.cancelled(batch))continue;
          const bins=await farm.collection('warehouse_locations').where('currentBatchId','==',batch.id).get();
          const sources=bins.docs.map(d=>d.data()).filter(l=>['RCN','FINISHED'].includes(l.zone));
          if(!sources.length || (sources.some(l=>l.zone==='FINISHED') && batch.kernelQcVerdict!=='PASS'))continue;
          const parts=await farm.collection('warehouse_parts').where('batchId','==',batch.id).get();
          const events=farm.collection('warehouse_notification_events');
          for(const source of sources) {
            const part=parts.docs.map(d=>d.data()).find(p=>p.code===source.code);
            const index=part?.partIndex||1;
            const event=await events.doc(D.key('sale:'+doc.id,String(batch.id),index)).get();
            const ready=event.exists && event.data().blocked
              ? await events.doc(D.key('sale:'+doc.id+':ready',String(batch.id),index)).get():null;
            const current=ready?.exists?ready:event;
            if(!current.exists || (current.data().state==='OPEN' &&
                (current.data().blocked || !current.data().buyerId || !current.data().offer ||
                 !dispatchEligible(locations.find(l=>l.code===current.data().to),D.programme(batch),
                   Number(current.data().kg)||0,locations,new Set([...reserved,...[...directed].filter(([id])=>id!==current.id).map(([,code])=>code)])))))
              {buyers.add(String(offer.buyerId));candidates.push({
                base:events.doc(D.key('sale:'+doc.id,String(batch.id),index)),
                ready:events.doc(D.key('sale:'+doc.id+':ready',String(batch.id),index)),
                before:current.exists?JSON.stringify(current.data()):''
              });}
          }
        }
      }
      for(const buyer of buyers)await dispatch(farm,buyer);
      for(const candidate of candidates) {
        const ready=await candidate.ready.get(), base=ready.exists?ready:await candidate.base.get();
        if(base.exists && JSON.stringify(base.data())!==candidate.before)stats.repaired++;
      }
    } catch(err) {
      stats.errors++;
      next=cursor;
      console.error('Dispatch repair failed',farm.id,err.message);
    } finally {
      await db.runTransaction(async tx=>{
        const snap=await tx.get(state);
        if(snap.exists && snap.data().lease===lease)
          tx.set(state,{cursor:next,lease:'',leaseUntil:0});
      });
    }
  }
  return stats;
}
module.exports={repairDispatch};

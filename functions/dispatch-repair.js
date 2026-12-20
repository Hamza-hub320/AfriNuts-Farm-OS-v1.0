// Revisit accepted offers that predate the lot-reference lookup correction.
const {FieldPath}=require('firebase-admin/firestore');
const D=require('./domain');
const PAGE_SIZE=25;
async function repairDispatch(db, resolveBatch, dispatch) {
  const {randomUUID}=require('node:crypto');
  const stats={scanned:0,errors:0};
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
      const buyers=new Set();
      for(const doc of page.docs) {
        stats.scanned++;
        const offer=doc.data();
        if(!offer.buyerId)continue;
        for(const ref of offer.batchIds||[]) {
          const batch=await resolveBatch(farm,String(ref));
          if(!batch || D.cancelled(batch))continue;
          const event=await farm.collection('warehouse_notification_events')
            .doc(D.key('sale:'+doc.id,String(batch.id),1)).get();
          if(!event.exists || (event.data().blocked && event.data().state==='OPEN'))
            buyers.add(String(offer.buyerId));
        }
      }
      for(const buyer of buyers)await dispatch(farm,buyer);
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

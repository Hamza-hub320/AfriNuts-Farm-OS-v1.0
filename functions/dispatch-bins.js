// Dispatch destinations must agree with the physical move's reservation guards.
const D=require('./domain');
const batchCollections=['rcn_quality_batches','kernel_quality_batches','quality_batches'];
async function removeStalePart(db,f,doc,locations) {
  const p=doc.data(), bin=locations.find(l=>l.code===p.code);
  if(!bin || bin.zone!=='DISPATCH' || bin.currentBatchId!=null || !Number.isSafeInteger(Number(p.batchId)))return false;
  return db.runTransaction(async tx=>{
    const part=await tx.get(doc.ref);
    if(!part.exists || part.data().code!==p.code || part.data().batchId!==p.batchId)return false;
    const location=await tx.get(f.collection('warehouse_locations').doc(p.code));
    if(!location.exists || location.data().currentBatchId!=null || location.data().zone!=='DISPATCH')return false;
    const batches=await Promise.all(batchCollections.map(c=>tx.get(f.collection(c).doc(String(p.batchId)))));
    const batch=batches.find(b=>b.exists)?.data();
    let stale=!batch || batch.batchStatus==='CANCELLED';
    if(!stale && part.data().confirmed) {
      const moves=await tx.get(f.collection('location_moves').where('batchId','==',Number(p.batchId)));
      stale=moves.docs.some(m=>{
        const v=m.data();
        return String(v.fromCode||'').startsWith('DSP-') && !v.toCode
          && Number(part.data().confirmedAt)>0 && Number(v.movedAt)>0
          && Number(v.movedAt)>=Number(part.data().confirmedAt);
      });
    }
    if(!stale)return false;
    // Same Firestore deletion consumed by WarehouseReadSync's existing part-delete path.
    tx.delete(doc.ref);return true;
  });
}
async function dispatchReservations(db,f,locations,clean=false) {
  const [parts,picks]=await Promise.all([
    f.collection('warehouse_parts').get(),
    f.collection('warehouse_processing_picks').where('status','==','PENDING').get()
  ]);
  const reserved=new Set();
  for(const doc of parts.docs) {
    const p=doc.data();
    if(clean && await removeStalePart(db,f,doc,locations))continue;
    if(p.code)reserved.add(p.code);
  }
  for(const doc of picks.docs)if(doc.data().stagingBin)reserved.add(doc.data().stagingBin);
  return reserved;
}
function dispatchEligible(bin,prog,kg,locations,reserved) {
  return !!bin && !reserved.has(bin.code) && D.eligible(bin,'DISPATCH',prog,kg)
    && D.bayFits(bin,prog,locations);
}
module.exports={dispatchReservations,dispatchEligible};

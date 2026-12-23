// Dispatch destinations must agree with the physical move's reservation guards.
const D=require('./domain');
const batchCollections=['rcn_quality_batches','kernel_quality_batches','quality_batches'];
function stalePartReason(p,batch,moves,parts,locations,stages) {
  if(!batch)return 'batch missing';
  if(batch.batchStatus==='CANCELLED')return 'batch cancelled';
  if(stages.some(s=>(D.json(s.correctionsJson,[])||[]).some(e=>e.event==='DISPOSED'))
      || moves.some(m=>String(m.reason||'').startsWith('Disposal exit')))return 'batch disposed';
  if(p.confirmed && Number(p.confirmedAt)>0 && moves.some(m=>String(m.fromCode||'').startsWith('DSP-')
      && m.fromCode===p.code && !m.toCode && Number(m.movedAt)>=Number(p.confirmedAt)))return 'dispatched out';
  if(!p.confirmed && parts.some(q=>q.confirmed && q.batchId===p.batchId && q.partIndex===p.partIndex
      && q.code!==p.code && locations.some(l=>l.code===q.code && String(l.currentBatchId)===String(p.batchId))))
    return 'superseded proposal';
  return null;
}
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
    const [moves,parts,stages]=await Promise.all([
      tx.get(f.collection('location_moves').where('batchId','==',Number(p.batchId))),
      tx.get(f.collection('warehouse_parts').where('batchId','==',p.batchId)),
      tx.get(f.collection('processing_stage_records').where('batchId','==',String(p.batchId)))
    ]);
    const otherParts=parts.docs.map(d=>d.data()).filter(q=>q.code!==p.code);
    const otherLocations=await Promise.all(otherParts.map(q=>tx.get(f.collection('warehouse_locations').doc(q.code))));
    const reason=stalePartReason(part.data(),batch,moves.docs.map(d=>d.data()),otherParts,
      otherLocations.filter(d=>d.exists).map(d=>({...d.data(),code:d.id})),stages.docs.map(d=>d.data()));
    if(!reason)return false;
    tx.delete(doc.ref);
    console.info('DispatchPick stale cleanup',p.code,reason);
    return true;
  });
}
function bestDispatchBin(locations,prog,kg,reserved) {
  const numeric=s=>Number.parseInt(s,10)||0;
  return locations.filter(l=>dispatchEligible(l,prog,kg,locations,reserved))
    .sort((a,b)=>String(a.bay||'').localeCompare(String(b.bay||'')) || numeric(a.rack)-numeric(b.rack)
      || Number(b.level)-Number(a.level) || String(a.code).localeCompare(String(b.code)))[0];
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
module.exports={dispatchReservations,dispatchEligible,bestDispatchBin,stalePartReason};

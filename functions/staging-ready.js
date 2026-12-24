// A request is ready only when every distinct physical part has been confirmed.
function allConfirmed(rows) {
  if(!rows.length)return false;
  const total=Number(rows[0].totalParts);
  return Number.isInteger(total)&&total>0&&rows.length===total&&
    new Set(rows.map(p=>p.partIndex)).size===total&&rows.every(p=>
      p.totalParts===total&&p.partIndex>=1&&p.partIndex<=total&&p.status==='CONFIRMED'&&!!p.stagingBin);
}
function stagingFields(rows) {
  if(!allConfirmed(rows))return null;
  const stagingBins=[...rows].sort((a,b)=>a.partIndex-b.partIndex).map(r=>({
    partIndex:r.partIndex,totalParts:r.totalParts,code:r.stagingBin,
    bags:Number(r.bags)||0,kg:Number(r.kg)||0,confirmedBy:r.confirmedBy||'',confirmedAt:Number(r.confirmedAt)||0
  }));
  return {stagingBins,units:stagingBins.reduce((n,r)=>n+r.bags,0),unit:'bags',
    kg:stagingBins.reduce((n,r)=>n+r.kg,0),zone:'STAGING'};
}
function stagingExitKind(reason) {
  const value=String(reason||'').trim().toLowerCase();
  if(value.startsWith('released to calibration'))return 'CALIBRATION';
  if(value.startsWith('staging released on finished putaway')
      ||value.startsWith('staging released on held putaway'))return 'PACKED';
  return null;
}
function stagingResolution(stagingBins,locations,moves,batchId) {
  if(!stagingBins?.length)return null;
  let packed=false;
  const allClear=stagingBins.every((b,i)=>{
    const audited=moves.some(m=>String(m.batchId)===String(batchId)&&m.fromCode===b.code
      &&Number(m.movedAt)>=Number(b.confirmedAt)&&stagingExitKind(m.reason));
    if(audited&&moves.some(m=>String(m.batchId)===String(batchId)&&m.fromCode===b.code
        &&Number(m.movedAt)>=Number(b.confirmedAt)&&stagingExitKind(m.reason)==='PACKED'))packed=true;
    return audited&&(!locations[i]||String(locations[i].currentBatchId)!==String(batchId));
  });
  return allClear?(packed?'STAGING_CLEARED_PACKED':'RELEASED_TO_CALIBRATION'):null;
}
function allReleased(stagingBins,locations,moves,batchId) {
  return stagingResolution(stagingBins,locations,moves,batchId)!==null;
}
module.exports={allConfirmed,stagingFields,allReleased,stagingResolution,stagingExitKind};

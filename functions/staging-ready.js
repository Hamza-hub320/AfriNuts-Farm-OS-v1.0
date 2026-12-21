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
function allReleased(stagingBins,locations,moves,batchId) {
  return !!stagingBins?.length && stagingBins.every((b,i)=>
    moves.some(m=>m.fromCode===b.code && String(m.reason||'').toLowerCase().startsWith('released to calibration')
      && Number(m.movedAt)>=b.confirmedAt) &&
    (!locations[i]||String(locations[i].currentBatchId)!==String(batchId)));
}
module.exports={allConfirmed,stagingFields,allReleased};

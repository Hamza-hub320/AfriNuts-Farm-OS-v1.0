// Project a processing request into one Supervisor notice, in physical part order.
function stagingProgress(picks, moves=[]) {
  if(!picks.length)return null;
  const total=Number(picks[0].totalParts);
  if(!Number.isInteger(total)||total<1)return null;
  const byIndex=new Map();
  for(const p of picks)if(p.status==='CONFIRMED' && p.partIndex>=1 && p.partIndex<=total
      && p.totalParts===total && p.stagingBin)byIndex.set(p.partIndex,p);
  const parts=[...byIndex.values()].sort((a,b)=>a.partIndex-b.partIndex).map(p=>({
    index:p.partIndex,bin:p.stagingBin,bags:Number(p.bags)||0,kg:Number(p.kg)||0,
    driver:p.confirmedBy||'',confirmedAt:Number(p.confirmedAt)||0
  }));
  const ready=parts.length===total;
  const releasedBins=parts.filter(p=>moves.some(m=>m.fromCode===p.bin
    && String(m.reason||'').toLowerCase().startsWith('released to calibration')
    && Number(m.movedAt)>=p.confirmedAt)).map(p=>p.bin);
  return {parts,totalParts:total,confirmedParts:parts.length,ready,releasedBins};
}
module.exports={stagingProgress};

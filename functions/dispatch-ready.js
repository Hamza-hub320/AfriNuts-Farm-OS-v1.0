/** Derive a handoff from confirmed physical moves for one approved sale. */
function dispatchFields(picks, occupied, moves, parts) {
  if(!picks.length || !occupied.length || occupied.some(l=>l.zone!=='DISPATCH'))return null;
  const total=Number(picks[0].totalParts)||1;
  if(picks.length!==total || occupied.length!==total || new Set(picks.map(p=>p.partIndex)).size!==total)return null;
  const rows=[];
  for(const p of [...picks].sort((a,b)=>a.partIndex-b.partIndex)){
    const move=moves.filter(m=>m.fromCode===p.from && occupied.some(l=>l.code===m.toCode)
      && String(m.reason||'').toLowerCase().startsWith('dispatch pick'))
      .sort((a,b)=>(b.movedAt||0)-(a.movedAt||0))[0];
    if(!move)return null;
    const part=parts.find(x=>x.code===move.toCode);
    if(parts.length && (!part || !part.confirmed))return null;
    rows.push({partIndex:p.partIndex,totalParts:total,code:move.toCode,
      units:Number(part?.bags??p.units)||0,unit:p.unit||'bags',kg:Number(part?.kg??p.kg)||0,
      confirmedBy:move.movedBy||'',confirmedAt:Number(move.movedAt)||0});
  }
  if(new Set(rows.map(r=>r.code)).size!==total)return null;
  return {dispatchBins:rows,units:rows.reduce((n,r)=>n+r.units,0),unit:rows[0].unit,
    kg:rows.reduce((n,r)=>n+r.kg,0),zone:'DISPATCH'};
}
function allDispatched(rows, locations, moves, batchId){
  return !!rows?.length && rows.every((r,i)=>
    (!locations[i]||String(locations[i].currentBatchId)!==String(batchId)) &&
    moves.some(m=>m.fromCode===r.code && !m.toCode && String(m.reason||'').startsWith('Dispatch → out')
      && Number(m.movedAt)>=Number(r.confirmedAt||0)));
}
module.exports={dispatchFields,allDispatched};

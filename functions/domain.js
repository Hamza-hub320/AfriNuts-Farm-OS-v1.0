const {createHash} = require('node:crypto');
const key = (...parts) => createHash('sha256').update(JSON.stringify(parts.map(String))).digest('hex');
const json = (s, fallback) => { try { return typeof s === 'string' ? JSON.parse(s) : s ?? fallback; } catch { return fallback; } };
const programme = b => b?.sourceType === 'OWN_FARM' ? 'ORG' : 'CONV';
const inspected = b => Number(b?.inspectionDate) > 0 && Number(b?.korGPerKg) > 0;
const grade = b => b?.kernelQcVerdict === 'FAIL' ? 'HELD — FAIL' : b?.regradeGrade || b?.qualityGrade || 'Unknown';
const dueSequence = (created, now) => Math.max(0, Math.floor((now-created)/900000));
const eligible = (l, zone, prog, kg) => l && l.zone === zone && l.currentBatchId == null
  && String(l.status).toLowerCase() !== 'blocked' && Number(l.capacityKg) >= kg
  && (!l.programmeRestriction || l.programmeRestriction === 'ANY' || l.programmeRestriction === prog);
const bestBin = (bins, zone, prog, kg) => bins.filter(l => eligible(l,zone,prog,kg))
  .sort((a,b) => a.capacityKg-b.capacityKg || String(a.code).localeCompare(String(b.code)))[0];
const approvedIds = buyer => {
  const allowed = new Set((buyer?.allowedBatchIds || []).map(String)), out = new Set();
  for (const e of buyer?.auditTrail || []) {
    const p=e.payload;
    if(e.action==='pending_assign_approved' && p?.kind==='batch' && p.mode!=='remove')
      for(const id of p.items || []) if(allowed.has(String(id))) out.add(String(id));
  }
  return out;
};
module.exports={key,json,programme,inspected,grade,dueSequence,eligible,bestBin,approvedIds};

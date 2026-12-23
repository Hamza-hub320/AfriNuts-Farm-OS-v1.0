const {createHash} = require('node:crypto');
const key = (...parts) => createHash('sha256').update(JSON.stringify(parts.map(String))).digest('hex');
const json = (s, fallback) => { try { return typeof s === 'string' ? JSON.parse(s) : s ?? fallback; } catch { return fallback; } };
const programme = b => {
  const token=String(b?.batchNumber||'').toUpperCase().split('-').find(t=>t==='ORG'||t==='CONV');
  return token || (b?.sourceType === 'OWN_FARM' ? 'ORG' : 'CONV');
};
// An ANY bin inherits its bay's designation. Conflicting designations block the bay.
const bayFits = (bin,prog,bins) => {
  const codes=new Set(bins.filter(l=>l.zone===bin.zone && l.bay===bin.bay)
    .map(l=>l.programmeRestriction).filter(p=>p && p!=='ANY').map(p=>String(p).toUpperCase()));
  return codes.size===0 || (codes.size===1 && codes.has(prog));
};
const inspected = b => Number(b?.inspectionDate) > 0 && Number(b?.korGPerKg) > 0;
const grade = b => b?.kernelQcVerdict === 'FAIL' ? 'HELD — FAIL' : b?.regradeGrade || b?.qualityGrade || 'Unknown';
// Firestore historically stored times as milliseconds, timestamps or strings.
const millis = value => {
  if(value && typeof value.toMillis==='function') value=value.toMillis();
  if(typeof value==='string' && !/^\d+(?:\.\d+)?$/.test(value)) value=Date.parse(value);
  const n=Number(value);
  if(!Number.isFinite(n)||n<=0)return 0;
  return n<100000000000 ? n*1000 : n;
};
// Prefer an existing server-normalized anchor. Firestore createTime is the
// fallback when a legacy device supplied a missing or future clock value.
const reminderAnchor = (event, createdTime, clock) => {
  for(const value of [event.reminderAnchorAt,event.readyAt,event.createdAt,createdTime]){
    const n=millis(value);
    if(n>0 && n<=clock)return n;
  }
  return clock;
};
const dueSequence = (created, clock) => {
  const n=Number(created), t=Number(clock);
  if(!Number.isFinite(n)||!Number.isFinite(t)||n<=0)return 0;
  return Math.min(3,Math.max(0,Math.floor((t-n)/900000)));
};
// Count published reminders independently of elapsed 15-minute intervals.
const reminderPlan = (event, createdTime, clock) => {
  if(event.state!=='OPEN'||event.blocked)return null;
  const anchor=reminderAnchor(event,createdTime,clock);
  const generation=Math.max(0,Math.floor(Number(event.deliverySequence)||0));
  const count=event.reminderCount==null ? (generation>0?1:0)
    : Math.max(0,Math.min(3,Math.floor(Number(event.reminderCount)||0)));
  const last=millis(event.remindedAt);
  const nextAt=Math.max(anchor+(count+1)*900000,
    count>0 && last>0 ? last+900000 : 0);
  return {anchor,generation,count,sendDue:count<3 && clock>=nextAt,nextAt};
};
const splitUnits = (total,index,parts) => Math.floor(total/parts)+(index<=total%parts?1:0);
const practicalCapacity = l => l.zone==='RCN' && Number(l.capacityKg)===1500 ? 18*STANDARD_JUTE_BAG_KG : Number(l.capacityKg)||0;
const standardRcnPallet = l => l?.zone==='RCN' && [1440,1500].includes(Number(l.capacityKg));
const unitsFit = (l,per) => standardRcnPallet(l) ? 18 : Math.floor((practicalCapacity(l)+0.000001)/per);
const fitsPart = (l,units,kg) => standardRcnPallet(l) && units>0 ? units<=18 : Number(l.capacityKg)+0.000001>=kg;

const eligible = (l, zone, prog, kg) => l && l.zone === zone && l.currentBatchId == null
  && String(l.status).toLowerCase() !== 'blocked' && practicalCapacity(l) >= kg
  && (!l.programmeRestriction || l.programmeRestriction === 'ANY' || l.programmeRestriction === prog);
const bestBin = (bins, zone, prog, kg, units=0, reserved=new Set()) => bins.filter(l =>
  !reserved.has(l.code) && (
  standardRcnPallet(l) && units>0 ? eligible(l,zone,prog,0) && fitsPart(l,units,kg) : eligible(l,zone,prog,kg)))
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
// Explicit intake corrections supplied in fix note 32. Unknown lots remain uncounted.
function recordedIntakeCorrection(batch) {
  const records={
    'AFN-COOP-ORG-261218-65D030':{kg:7200,bags:90},
    'AFN-COOP-CONV-261217-746AFF':{kg:2000,bags:25}
  };
  const record=records[batch?.batchNumber];
  return record && Number(batch.weightKg)===record.kg && !(Number(batch.bagCount)>0)
    ? record.bags : 0;
}
const STANDARD_JUTE_BAG_KG = 80; // Estimate until the operator counts the bags.
const estimatedBags = kg => Math.max(1,Math.round(Number(kg)/STANDARD_JUTE_BAG_KG));
const shortLot = (lot, programme) => {
  const s=String(lot||'').trim(), tail=s.split('-').pop();
  if(!programme && /^LOT-(ORG|CONV)-[A-Z0-9]+$/i.test(s))return s;
  return tail ? 'LOT-'+(programme||'CONV')+'-'+tail : 'Lot';
};
function partialSplit(available,capacityBins,units,kg) {
  if(!(units>0&&kg>0)||!capacityBins.length)return [];
  const per=kg/units, maxUnits=Math.max(...capacityBins.map(l=>unitsFit(l,per)));
  if(maxUnits<1)return [];
  const free=[...available].sort((a,b)=>String(a.code).localeCompare(String(b.code)));
  const result=[];let remaining=units,used=0;
  for(const bin of free){
    const n=Math.min(remaining,unitsFit(bin,per));
    if(n<1)continue;
    const weight=n===remaining?kg-used:per*n;
    result.push({bin,units:n,kg:weight});remaining-=n;used+=weight;
    if(!remaining)return result;
  }
  while(remaining>0){
    const n=Math.min(remaining,maxUnits),weight=n===remaining?kg-used:per*n;
    result.push({bin:null,units:n,kg:weight});remaining-=n;used+=weight;
  }
  return result;
}
function splitBins(all, zone, prog, kg, units=0) {
  const candidates=all.filter(l=>eligible(l,zone,prog,0))
    .sort((a,b)=>String(a.code).localeCompare(String(b.code)));
  const groups=[...new Set(candidates.map(l=>l.bay))].map(b=>candidates.filter(l=>l.bay===b));
  groups.push(candidates);
  for(const group of groups){
    if(units>0){
      const result=partialSplit(group,group,units,kg);
      if(result.length && result.every(p=>p.bin))return result;
      continue;
    }
    for(let n=2;n<=group.length;n++){
      const available=[...group].sort((a,b)=>practicalCapacity(a)-practicalCapacity(b));
      const result=[];
      for(let i=0;i<n;i++){
        const j=available.findIndex(l=>practicalCapacity(l)+1e-8>=kg/n);
        if(j<0)break;
        result.push({bin:available.splice(j,1)[0],kg:kg/n,units:0});
      }
      if(result.length===n)return result;
    }
  }
  return [];
}
const unitsForWeight = (total,lotKg,partKg) => Math.max(1,Math.round(partKg/(lotKg/total)));
const quantity = event => {
  const unit=event.unit||'bags',units=Number(event.units)||0;
  if(!units && unit!=='bags')return 'Cartons to count';
  const count=units||estimatedBags(event.kg);
  return count+' '+unit+((event.estimatedUnits||!units)?' (est.)':'');
};
const warehouseMessage = (token,title,body,data) => ({
  token, notification:{title,body}, data,
  android:{priority:'high',notification:{channelId:'warehouse_tasks_v3',
    clickAction:'com.afrinuts.farmos.WAREHOUSE_TASK',visibility:'public',
    sound:'warehouse_task_tone',defaultVibrateTimings:true}}
});
const cancelled = b => ['CANCEL_PENDING','CANCELLED'].includes(b?.batchStatus);
function cancelBlock(b,h={}) {
  if(h.confirmed)return 'Putaway already confirmed';
  if(h.occupied || b?.locationCode)return 'Bin already occupied';
  if(h.stage)return 'Processing history exists';
  if(h.offer)return 'Sale offer exists';
  if(h.financial || h.move)return 'Financial or movement history exists';
  if(b?.kernelQcDate || b?.productType==='KERNEL' || b?.kernelOutputKg>0)return 'Batch is packed or processed';
  return '';
}
module.exports={cancelled,cancelBlock,fitsPart,standardRcnPallet,practicalCapacity,unitsForWeight,recordedIntakeCorrection,quantity,partialSplit,bayFits,splitUnits,millis,reminderAnchor,reminderPlan,warehouseMessage,STANDARD_JUTE_BAG_KG,estimatedBags,shortLot,splitBins,key,json,programme,inspected,grade,dueSequence,eligible,bestBin,approvedIds};

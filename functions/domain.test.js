const test=require('node:test');
const assert=require('node:assert/strict');
const D=require('./domain');
test('event keys are stable per trigger, batch and physical part',()=>{
  assert.equal(D.key('intake:1','42',1),D.key('intake:1',42,1));
  assert.notEqual(D.key('intake:1',42,1),D.key('intake:1',42,2));
  assert.notEqual(D.key('intake:1',42,1),D.key('kernel:1',42,1));
});
test('reminders advance only at 15 minute boundaries',()=>{
  assert.equal(D.dueSequence(1000,900999),0);
  assert.equal(D.dueSequence(1000,901000),1);
  assert.equal(D.dueSequence(1000,2701000),3);
  assert.equal(D.dueSequence(1000,3601000),3);
});
test('best fit excludes occupied, blocked, wrong programme and wrong zone',()=>{
  const bins=[
    {code:'A',zone:'RCN',programmeRestriction:'CONV',capacityKg:1500},
    {code:'B',zone:'RCN',programmeRestriction:'CONV',capacityKg:6000},
    {code:'C',zone:'RCN',programmeRestriction:'ORG',capacityKg:1000},
    {code:'D',zone:'RCN',capacityKg:950,currentBatchId:1},
    {code:'E',zone:'RCN',capacityKg:950,status:'blocked'},
    {code:'F',zone:'HELD',capacityKg:950}
  ];
  assert.equal(D.bestBin(bins,'RCN','CONV',900).code,'A');
  assert.equal(D.bestBin(bins,'RCN','CONV',6000).code,'B');
  assert.equal(D.bestBin(bins,'RCN','CONV',6001),undefined);
});
test('only approved batch assignments still allowed by the buyer count',()=>{
  const b={allowedBatchIds:['1','2'],auditTrail:[
    {action:'pending_assign_approved',payload:{kind:'batch',items:[1,3],mode:'add'}},
    {action:'pending_assign_approved',payload:{kind:'batch',items:[2],mode:'remove'}}
  ]};
  assert.deepEqual([...D.approvedIds(b)],['1']);
});
test('intake requires actual inspection measurements',()=>{
  assert.equal(D.inspected({inspectionDate:1,korGPerKg:0}),false);
  assert.equal(D.inspected({inspectionDate:1,korGPerKg:12}),true);
});

test('split proposals name eligible bins and preserve carton totals',()=>{
  const bins=[1,2].map(i=>({code:'FIN-B-0'+i+'-1',bay:'B',zone:'FINISHED',capacityKg:1500,programmeRestriction:'CONV'}));
  const parts=D.splitBins(bins,'FINISHED','CONV',1590,72);
  assert.equal(parts.length,2);
  assert.equal(parts.reduce((n,p)=>n+p.units,0),72);
  assert.equal(parts.reduce((n,p)=>n+p.kg,0),1590);
  assert.ok(parts.every(p=>p.kg<=1500));
  assert.equal(D.splitBins(bins,'FINISHED','ORG',1590,72).length,0);
});
test('lot identifiers are shortened without supplier names',()=>{
  assert.equal(D.shortLot('AFN-COOP-CONV-261217-82267F','CONV'),'LOT-CONV-82267F');
  assert.equal(D.shortLot('LOT-ORG-7A3F21','ORG'),'LOT-ORG-7A3F21');
});

test('warehouse push has a system notification and valid Android delivery options',()=>{
  const path=require('node:path');
  const sdk=require(path.join(path.dirname(require.resolve('firebase-admin')),'messaging/messaging-internal.js'));
  const message=D.warehouseMessage('test-token','New putaway task','LOT-CONV-ABC · Intake → RCN-A-01-1',
    {type:'warehouse_task',sourceBin:'Intake',eventId:'event'});
  assert.equal(message.notification.title,'New putaway task');
  assert.equal(message.android.priority,'high');
  assert.equal(message.android.notification.visibility,'public');
  assert.equal(message.data.from,undefined);
  assert.doesNotThrow(()=>sdk.validateMessage(message));
});
test('estimated bag splits preserve whole units and total weight',()=>{
  assert.equal(D.estimatedBags(2000),25);
  const bins=[1,2].map(i=>({code:'RCN-B-0'+i+'-1',bay:'B',zone:'RCN',capacityKg:1500,programmeRestriction:'CONV'}));
  const parts=D.splitBins(bins,'RCN','CONV',2000,D.estimatedBags(2000));
  assert.deepEqual(parts.map(p=>p.units),[18,7]);
  assert.deepEqual(parts.map(p=>p.kg),[1440,560]);
  assert.equal(parts.reduce((n,p)=>n+p.kg,0),2000);
});
test('reminders use a stable server fallback for absent and future legacy clocks',()=>{
  const t=1800000000000,created=t-16*60000;
  assert.equal(D.reminderPlan({state:'OPEN',createdAt:t+3600000}, {toMillis:()=>created},t).sendDue,true);
  assert.equal(D.reminderPlan({state:'OPEN'}, {toMillis:()=>created},t).anchor,created);
  assert.equal(D.reminderPlan({state:'OPEN',createdAt:'invalid'}, {toMillis:()=>created},t).sendDue,true);
  assert.equal(D.reminderPlan({state:'OPEN',reminderAnchorAt:created,readyAt:t},null,t).anchor,created);
  assert.equal(D.reminderPlan({state:'OPEN',createdAt:new Date(created).toISOString()},null,t).sendDue,true);
});
test('reminders count publications, including after an outage, and stop on confirmation',()=>{
  const t=1800000000000;
  const event={state:'OPEN',createdAt:t,seenAt:t+1000,dismissed:true,deliverySequence:0,reminderCount:0};
  assert.equal(D.reminderPlan(event,null,t+899999).sendDue,false);
  assert.equal(D.reminderPlan(event,null,t+900000).sendDue,true);
  // An index outage lasting 46 minutes produces the first reminder only.
  assert.equal(D.reminderPlan(event,null,t+46*60000).count,0);
  assert.equal(D.reminderPlan(event,null,t+46*60000).sendDue,true);
  Object.assign(event,{deliverySequence:1,reminderCount:1,remindedAt:t+46*60000});
  assert.equal(D.reminderPlan(event,null,t+60*60000).sendDue,false);
  assert.equal(D.reminderPlan(event,null,t+61*60000).sendDue,true);
  Object.assign(event,{deliverySequence:2,reminderCount:2,remindedAt:t+61*60000});
  assert.equal(D.reminderPlan(event,null,t+76*60000).sendDue,true);
  Object.assign(event,{deliverySequence:3,reminderCount:3,remindedAt:t+76*60000});
  assert.equal(D.reminderPlan(event,null,t+100*60000).sendDue,false);
  assert.equal(D.reminderPlan({...event,state:'DONE'},null,t+100*60000),null);
  assert.equal(D.reminderPlan({...event,blocked:true},null,t+100*60000),null);
  assert.equal(D.reminderPlan({state:'OPEN',createdAt:t,deliverySequence:3,remindedAt:t+900000},null,t+900000).count,1);
});
test('recorded bags split into whole units without inflating totals',()=>{
  assert.equal(D.splitUnits(25,1,2),13);
  assert.equal(D.splitUnits(25,2,2),12);
});

test('cooperative organic lot stays in ORG bays and exposes missing fifth part',()=>{
  const prog=D.programme({batchNumber:'AFN-COOP-ORG-261218-65D030',sourceType:'COOPERATIVE'});
  assert.equal(prog,'ORG');
  const org=Array.from({length:4},(_,i)=>({code:'RCN-A-0'+(i+1)+'-1',bay:'A',zone:'RCN',programmeRestriction:'ORG',capacityKg:1500}));
  const conv={code:'RCN-B-06-1',bay:'B',zone:'RCN',programmeRestriction:'CONV',capacityKg:1500};
  const any={...conv,code:'RCN-B-07-1',programmeRestriction:'ANY'};
  const all=[...org,conv,any],capacity=all.filter(l=>D.bayFits(l,prog,all));
  const plan=D.partialSplit(capacity,capacity,90,7200);
  assert.equal(plan.length,5);
  assert.equal(plan.filter(p=>p.bin).length,4);
  assert.ok(plan.filter(p=>p.bin).every(p=>p.bin.bay==='A'));
  assert.equal(plan[4].bin,null);
  assert.equal(plan.reduce((n,p)=>n+p.units,0),90);
  assert.equal(plan.reduce((n,p)=>n+p.kg,0),7200);
  assert.equal(D.shortLot('LOT-CONV-65D030',prog),'LOT-ORG-65D030');
});

test('banner and push quantities preserve recorded bag counts',()=>{
  assert.equal(D.quantity({units:18,unit:'bags',kg:1440,estimatedUnits:false}),'18 bags');
  assert.equal(D.quantity({units:12,unit:'bags',kg:960,estimatedUnits:false}),'12 bags');
  assert.equal(D.quantity({units:12,unit:'bags',kg:960,estimatedUnits:true}),'12 bags (est.)');
});

test('recorded intake corrections match only the supplied lot and weight',()=>{
  const lot={batchNumber:'AFN-COOP-ORG-261218-65D030',weightKg:7200};
  assert.equal(D.recordedIntakeCorrection(lot),90);
  assert.equal(D.recordedIntakeCorrection({...lot,weightKg:7100}),0);
  assert.equal(D.recordedIntakeCorrection({...lot,bagCount:91}),0);
  assert.equal(D.recordedIntakeCorrection({batchNumber:'AFN-COOP-CONV-261217-746AFF',weightKg:2000}),25);
  assert.equal(D.recordedIntakeCorrection({batchNumber:'OTHER',weightKg:7200}),0);
});

test('practical RCN splits fill first and retain blocked remainder',()=>{
  const bins=[1,2].map(i=>({code:'RCN-C01-01-'+i,bay:'C01',zone:'RCN',capacityKg:1500,programmeRestriction:'CONV'}));
  assert.deepEqual(D.splitBins(bins,'RCN','CONV',2880,36).map(p=>p.units),[18,18]);
  const partial=D.partialSplit(bins.slice(0,1),bins,25,2000);
  assert.deepEqual(partial.map(p=>p.units),[18,7]);
  assert.equal(partial[1].bin,null);
  assert.equal(partial.reduce((n,p)=>n+p.kg,0),2000);
});

test('physical bag count governs RCN pallets when weight differs from estimate',()=>{
  const bins=[1,2].map(i=>({code:'RCN-C01-01-'+i,bay:'C01',zone:'RCN',capacityKg:1500,programmeRestriction:'CONV'}));
  const parts=D.splitBins(bins,'RCN','CONV',2050,25);
  assert.deepEqual(parts.map(p=>p.units),[18,7]);
  assert.deepEqual(parts.map(p=>p.kg),[1476,574]);
  assert.ok(D.fitsPart(bins[0],18,1476));
  assert.ok(!D.fitsPart(bins[0],19,1400));
  assert.equal(D.bestBin(bins,'RCN','CONV',1476,18).code,bins[0].code);
  assert.equal(D.bestBin(bins,'RCN','CONV',1400,19),undefined);
  assert.deepEqual(D.partialSplit(bins.slice(0,1),bins,25,2050).map(p=>p.units),[18,7]);
});

test('cancellation guards physical and financial history',()=>{
  assert.equal(D.cancelBlock({productType:'RCN'},{}),'');
  for(const key of ['confirmed','occupied','stage','offer','financial','move'])
    assert.ok(D.cancelBlock({productType:'RCN'},{[key]:true}),key);
  assert.ok(D.cancelBlock({locationCode:'RCN-C01-01-1'}));
  assert.ok(D.cancelBlock({kernelQcDate:10}));
  assert.ok(D.cancelled({batchStatus:'CANCEL_PENDING'}));
  assert.ok(D.cancelled({batchStatus:'CANCELLED'}));
  assert.ok(!D.cancelled({batchStatus:'ACTIVE'}));
});

test('mixed held bay accepts both programmes in separate bins',()=>{
  const bins=[1,2].map(i=>({code:'HELD-M01-0'+i+'-1',zone:'HELD',bay:'M01',programmeRestriction:'ANY',capacityKg:1500,status:'held'}));
  assert.equal(D.bayFits(bins[0],'ORG',bins),true);
  assert.equal(D.bayFits(bins[1],'CONV',bins),true);
});

test('dispatch skips part and processing reservations for the next eligible bin',()=>{
  const bins=['A','B','C'].map(code=>({code,zone:'DISPATCH',bay:'C01',capacityKg:2000}));
  const reserved=new Set(['A','B']);
  assert.equal(D.bestBin(bins,'DISPATCH','CONV',1440,0,reserved).code,'C');
  const {dispatchEligible}=require('./dispatch-bins');
  assert.equal(dispatchEligible(bins[0],'CONV',1440,bins,reserved),false);
  assert.equal(dispatchEligible(bins[2],'CONV',1440,bins,reserved),true);
});

const {bestDispatchBin,stalePartReason}=require('./dispatch-bins');
test('dispatch selection respects reservations, bay programme and warehouse order',()=>{
  const bins=[
    {code:'C2',zone:'DISPATCH',bay:'C',rack:'02',level:1,capacityKg:2000,programmeRestriction:'CONV'},
    {code:'C1L1',zone:'DISPATCH',bay:'C',rack:'01',level:1,capacityKg:2000},
    {code:'C1L2',zone:'DISPATCH',bay:'C',rack:'01',level:2,capacityKg:2000},
    {code:'D1',zone:'DISPATCH',bay:'D',rack:'01',level:1,capacityKg:2000,programmeRestriction:'ORG'}
  ];
  assert.equal(bestDispatchBin(bins,'CONV',1440,new Set()).code,'C1L2');
  assert.equal(bestDispatchBin(bins,'CONV',1440,new Set(['C1L2'])).code,'C1L1');
  assert.equal(bestDispatchBin(bins,'CONV',1440,new Set(['C1L2','C1L1','C2'])),undefined);
});
test('stale dispatch reservations require evidence',()=>{
  const p={batchId:12,partIndex:1,code:'DSP-A',confirmed:true,confirmedAt:100};
  const batch={batchStatus:'ACTIVE'};
  assert.equal(stalePartReason(p,batch,[],[],[],[]),null);
  assert.equal(stalePartReason(p,batch,[{fromCode:'DSP-A',movedAt:99}],[],[],[]),null);
  assert.equal(stalePartReason(p,batch,[{fromCode:'DSP-B',movedAt:101}],[],[],[]),null);
  assert.equal(stalePartReason(p,batch,[{fromCode:'DSP-A',movedAt:101}],[],[],[]),'dispatched out');
  const proposal={...p,confirmed:false};
  const other={...p,code:'DSP-B'};
  assert.equal(stalePartReason(proposal,batch,[],[other],[{code:'DSP-B',currentBatchId:12}],[]),'superseded proposal');
  assert.equal(stalePartReason(proposal,batch,[],[other],[{code:'DSP-B',currentBatchId:13}],[]),null);
  assert.equal(stalePartReason(p,batch,[],[],[],[{correctionsJson:'[{"event":"DISPOSED"}]'}]),'batch disposed');
});

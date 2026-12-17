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

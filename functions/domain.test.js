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
  assert.equal(D.dueSequence(1000,3601000),4);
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

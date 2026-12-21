const test=require('node:test'),assert=require('node:assert/strict');
const {stagingProgress}=require('./staging-ready');
const p=(index,status='CONFIRMED')=>({partIndex:index,totalParts:2,status,stagingBin:'STG-'+index,
  bags:10,kg:800,confirmedBy:'Driver',confirmedAt:100+index});
test('partial picks never allow release',()=>{
  const s=stagingProgress([p(2,'PENDING'),p(1)]);
  assert.equal(s.ready,false);assert.deepEqual(s.parts.map(x=>x.bin),['STG-1']);
});
test('all parts ready and only later physical releases count',()=>{
  const s=stagingProgress([p(2),p(1)],[{fromCode:'STG-1',reason:'Released to calibration',movedAt:100},
    {fromCode:'STG-2',reason:'Released to calibration',movedAt:200}]);
  assert.equal(s.ready,true);assert.deepEqual(s.releasedBins,['STG-2']);
});

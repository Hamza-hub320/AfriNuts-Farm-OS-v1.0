const test=require('node:test'),assert=require('node:assert/strict');
const {allConfirmed,stagingFields,allReleased}=require('./staging-ready');
const p=(index,status='CONFIRMED')=>({partIndex:index,totalParts:2,status,stagingBin:'STG-'+index,
  bags:10,kg:800,confirmedBy:'Driver',confirmedAt:100+index});
test('partial and duplicate confirmations produce no event fields',()=>{
  assert.equal(stagingFields([p(1),p(2,'PENDING')]),null);
  assert.equal(allConfirmed([p(1)]),false);
  assert.equal(allConfirmed([p(1),p(1)]),false);
});
test('last part produces sorted bins and totals',()=>{
  const f=stagingFields([p(2),p(1)]);
  assert.deepEqual(f.stagingBins.map(b=>b.code),['STG-1','STG-2']);
  assert.equal(f.units,20);assert.equal(f.kg,1600);assert.equal(f.unit,'bags');
  assert.deepEqual(stagingFields([p(1),p(2)]),f);
});
test('notice closes only after every audited release and physical vacancy',()=>{
  const bins=stagingFields([p(1),p(2)]).stagingBins;
  const moves=[{fromCode:'STG-1',reason:'Released to calibration',movedAt:200},
    {fromCode:'STG-2',reason:'Released to calibration',movedAt:201}];
  assert.equal(allReleased(bins,[{}, {currentBatchId:42}],moves,42),false);
  assert.equal(allReleased(bins,[{},{}],moves.slice(0,1),42),false);
  assert.equal(allReleased(bins,[{},{}],moves,42),true);
  assert.equal(allReleased(bins,[{},{}],[...moves.slice(0,1),{...moves[1],movedAt:1}],42),false);
});

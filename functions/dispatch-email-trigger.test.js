const test = require('node:test');
const assert = require('node:assert/strict');
const {isConfirmedDispatch} = require('./dispatch-email-trigger');
test('only confirmed outbound dispatch moves qualify', () => {
  assert.equal(isConfirmedDispatch({fromCode:'DSP-C01-01-1', toCode:null, reason:'Dispatch → out · Buyer · OFFER-1'}), true);
  for (const m of [null, {}, {fromCode:'FIN-A',toCode:'DSP-C01',reason:'Pick'},
    {fromCode:'DSP-C01',toCode:null,reason:'Approval'},
    {fromCode:'DSP-C01',toCode:'FIN-A',reason:'Dispatch → out · Buyer'}])
    assert.equal(isConfirmedDispatch(m), false);
});

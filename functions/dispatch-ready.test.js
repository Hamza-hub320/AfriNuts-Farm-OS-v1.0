const test=require('node:test'), assert=require('node:assert/strict');
const {dispatchFields,allDispatched}=require('./dispatch-ready');
const picks=[1,2].map(i=>({partIndex:i,totalParts:2,from:'FIN-'+i,units:i*3,kg:i*100,unit:'cartons'}));
const locations=[1,2].map(i=>({code:'DSP-'+i,zone:'DISPATCH',currentBatchId:7}));
const moves=[1,2].map(i=>({fromCode:'FIN-'+i,toCode:'DSP-'+i,reason:'Dispatch pick',movedAt:10}));
test('only publishes after every part has a physical pick',()=>{
  assert.equal(dispatchFields(picks,locations.slice(0,1),moves,[]),null);
  const f=dispatchFields(picks,locations,moves,[]);
  assert.equal(f.units,9);assert.equal(f.kg,300);assert.equal(f.unit,'cartons');
});
test('closes only after all bins have dispatch-out audits',()=>{
  const rows=dispatchFields(picks,locations,moves,[]).dispatchBins;
  const out=[1,2].map(i=>({fromCode:'DSP-'+i,toCode:null,reason:'Dispatch → out',movedAt:11}));
  assert.equal(allDispatched(rows,[null,null],out.slice(0,1),7),false);
  assert.equal(allDispatched(rows,[null,null],out,7),true);
});

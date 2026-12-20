// Exercises the real scheduled repair against isolated emulator data.
if(!process.env.FIRESTORE_EMULATOR_HOST)throw Error('Firestore emulator required');
process.env.GCLOUD_PROJECT='demo-afrinuts-warehouse';
const assert=require('node:assert/strict');
const {remind}=require('./index');
const db=require('firebase-admin/firestore').getFirestore();
const farm=db.collection('farms').doc('77778');
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function run(){
  const batch={id:112,batchNumber:'LOT-CONV-112',productType:'RCN',weightKg:2000,kernelQcVerdict:'PASS'};
  await farm.collection('rcn_quality_batches').doc('112').set(batch);
  await farm.collection('processing_stage_records').doc('pack').set({batchId:'112',stage:9,outputWeightKg:530,stageDataJson:'{"Carton count":24}'});
  await farm.collection('sale_offers').doc('offer').set({status:'ACCEPTED',buyerId:'buyer',batchIds:[batch.batchNumber]});
  await farm.collection('buyers').doc('buyer').set({allowedBatchIds:[batch.batchNumber],
    auditTrail:[{action:'pending_assign_approved',payload:{kind:'batch',mode:'add',items:[batch.batchNumber]}}]});
  const events=farm.collection('warehouse_notification_events');
  const dispatchEvents=async()=> (await events.where('batchId','==',112).get()).docs.filter(d=>d.data().type==='DISPATCH');
  await sleep(2500);
  assert.equal((await dispatchEvents()).length,0,'no source means no dispatch');
  const bins=farm.collection('warehouse_locations');
  for(const [code,zone,occupied] of [['FIN-C01-01-1','FINISHED',112],['FIN-C01-02-1','FINISHED',112],
      ['DSP-C01-01-1','DISPATCH',null],['DSP-C01-02-1','DISPATCH',null]]) {
    await bins.doc(code).set({code,zone,programmeRestriction:'CONV',capacityKg:1500,currentBatchId:occupied});
  }
  for(const [index,kg,units] of [[1,200,8],[2,330,16]]) {
    const code='FIN-C01-0'+index+'-1';
    await farm.collection('warehouse_parts').doc('part'+index).set({id:'part'+index,batchId:112,code,partIndex:index,totalParts:2,kg,bags:units,confirmed:true});
  }
  await sleep(1000);
  await remind.run({});
  await remind.run({});
  const found=await dispatchEvents();
  assert.equal(found.length,2);
  const parts=found.map(d=>d.data()).sort((a,b)=>a.partIndex-b.partIndex);
  assert.deepEqual(parts.map(p=>[p.partIndex,p.totalParts,p.kg,p.units,p.state]),[[1,2,200,8,'OPEN'],[2,2,330,16,'OPEN']]);
  await found[0].ref.update({state:'DONE'});
  await remind.run({});
  assert.equal((await found[0].ref.get()).data().state,'DONE');
  assert.equal((await dispatchEvents()).length,2);
  const raw={id:113,batchNumber:'LOT-CONV-113',productType:'RCN',weightKg:2000,bagCount:25};
  const cancelled={...raw,id:114,batchNumber:'LOT-CONV-114',batchStatus:'CANCELLED'};
  const exported={...raw,id:115,batchNumber:'LOT-CONV-115'};
  for(const b of [raw,cancelled,exported])await farm.collection('rcn_quality_batches').doc(String(b.id)).set(b);
  await farm.collection('sale_offers').doc('offer-raw').set({status:'ACCEPTED',buyerId:'buyer-raw',
    batchIds:[raw.batchNumber,cancelled.batchNumber,exported.batchNumber]});
  await farm.collection('buyers').doc('buyer-raw').set({allowedBatchIds:[raw.batchNumber,cancelled.batchNumber,exported.batchNumber],
    auditTrail:[{action:'pending_assign_approved',payload:{kind:'batch',mode:'add',
      items:[raw.batchNumber,cancelled.batchNumber,exported.batchNumber]}}]});
  await sleep(1500);
  for(const id of [113,114,115])await bins.doc('RCN-C01-0'+(id-112)+'-1').set({
    code:'RCN-C01-0'+(id-112)+'-1',zone:'RCN',programmeRestriction:'CONV',capacityKg:2500,currentBatchId:id});
  await bins.doc('DSP-C01-03-1').set({code:'DSP-C01-03-1',zone:'DISPATCH',programmeRestriction:'CONV',capacityKg:2500,currentBatchId:null});
  await farm.collection('location_moves').doc('out-115').set({batchId:115,fromCode:'DSP-C01-04-1',toCode:null});
  await remind.run({});
  const byId=async id=>(await events.where('batchId','==',id).get()).docs.map(d=>d.data()).filter(d=>d.type==='DISPATCH');
  const rawEvents=await byId(113);
  assert.equal(rawEvents.length,1);assert.equal(rawEvents[0].kg,2000);assert.equal(rawEvents[0].units,25);
  assert.equal(rawEvents[0].unit,'bags');
  assert.equal((await byId(114)).length,0);assert.equal((await byId(115)).length,0);
  console.log('Dispatch repair and idempotence passed');
}
run().then(()=>process.exit(0)).catch(e=>{console.error(e);process.exit(1)});

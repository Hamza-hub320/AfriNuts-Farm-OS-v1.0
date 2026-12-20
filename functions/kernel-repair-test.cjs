// Run only in the Firebase emulator suite.
const assert=require('node:assert/strict');
if(!process.env.FIRESTORE_EMULATOR_HOST)throw Error('Local Firestore emulator required');
process.env.FUNCTIONS_EMULATOR='true';
process.env.GCLOUD_PROJECT='demo-afrinuts-warehouse';
const functions=require('./index');
const {getFirestore}=require('firebase-admin/firestore');
const db=getFirestore(),f=db.collection('farms').doc('77778');
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function events(id){return (await f.collection('warehouse_notification_events').where('batchId','==',id).get()).docs.map(d=>d.data());}
async function main(){
  const bins=f.collection('warehouse_locations'),lots=f.collection('rcn_quality_batches');
  for(const [code,zone] of [['FIN-C01-01-1','FINISHED'],['HELD-C01-01-1','HELD'],['DSP-C01-01-1','DISPATCH']])
    await bins.doc(code).set({code,zone,bay:'C01',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:code.startsWith('DSP')?504:null});
  for(const [id,verdict,status] of [[501,'PASS','ACTIVE'],[502,'FAIL','ACTIVE'],[503,'PASS','CANCELLED'],[504,'PASS','ACTIVE']]){
    await lots.doc(String(id)).set({id,farmId:77778,productType:'RCN',batchNumber:'LOT-CONV-'+id,
      weightKg:2000,kernelQcDate:12345,kernelQcVerdict:verdict,kernelQcBy:'QC',batchStatus:status});
  }
  // Simulate historical verdicts for which the original trigger did not create an event.
  await sleep(1500);
  for(const id of [501,502,503,504]){
    await f.collection('processing_stage_records').doc('pack-'+id).set({batchId:String(id),stage:9,outputWeightKg:530,stageDataJson:'{"Carton count":12}'});
    await lots.doc(String(id)).update({updatedAt:Date.now()});
  }
  await sleep(1500);
  for(const id of [501,502,503,504])assert.equal((await events(id)).length,0,'unrelated update must not create events');
  await functions.remind.run({});
  for(const [id,zone,to] of [[501,'FINISHED','FIN-C01-01-1'],[502,'HELD','HELD-C01-01-1']]){
    const e=await events(id);assert.equal(e.length,1);assert.equal(e[0].state,'OPEN');assert.equal(e[0].zone,zone);
    assert.equal(e[0].to,to);assert.equal(e[0].kg,530);assert.equal(e[0].recipientRole,'FORKLIFT_OPERATOR');
  }
  for(const id of [503,504])assert.equal((await events(id)).length,0,'cancelled or dispatched lot not repaired');
  await functions.remind.run({});
  for(const id of [501,502])assert.equal((await events(id)).length,1,'no duplicate repair');
  // A physically stored lot with no event must also remain untouched.
  await bins.doc('FIN-C01-02-1').set({code:'FIN-C01-02-1',zone:'FINISHED',bay:'C01',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:505});
  await lots.doc('505').set({id:505,farmId:77778,productType:'RCN',batchNumber:'LOT-CONV-505',weightKg:2000,kernelQcDate:12345,kernelQcVerdict:'PASS'});
  await f.collection('processing_stage_records').doc('pack-505').set({batchId:'505',stage:9,outputWeightKg:530});
  await sleep(1000);await functions.remind.run({});assert.equal((await events(505)).length,0,'already stored');
  console.log('Kernel QC repair integration passed');
}
main().then(()=>process.exit(0)).catch(e=>{console.error(e);process.exit(1);});

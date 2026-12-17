const assert=require('node:assert/strict');
if(!process.env.FIRESTORE_EMULATOR_HOST)throw Error('Local Firestore emulator required');
process.env.FUNCTIONS_EMULATOR='true';
process.env.GCLOUD_PROJECT='demo-afrinuts-warehouse';
const functions=require('./index');
const {getFirestore}=require('firebase-admin/firestore');
const db=getFirestore();
async function main(){
  const farm=db.collection('farms').doc('orphan-reminder-test');
  const ref=farm.collection('warehouse_notification_events').doc('seen-task');
  const blocked=farm.collection('warehouse_notification_events').doc('blocked-task');
  const start=Date.now()-16*60000;
  await ref.set({state:'OPEN',createdAt:start,seenAt:start+1000,deliverySequence:0});
  await blocked.set({state:'OPEN',createdAt:start,blocked:true,deliverySequence:0});
  assert.equal((await farm.get()).exists,false);
  await functions.remind.run({});
  let a=(await ref.get()).data();
  assert.equal(a.deliverySequence,1);
  assert.equal(a.supervisorVisible,true);
  assert.equal(a.reminderPendingSequence,0);
  assert.equal((await blocked.get()).data().deliverySequence,0);
  await functions.remind.run({});
  assert.equal((await ref.get()).data().deliverySequence,1);
  // A delayed scheduler does not skip the second or third publication.
  await ref.update({reminderAnchorAt:Date.now()-46*60000,remindedAt:Date.now()-16*60000});
  await functions.remind.run({});
  assert.equal((await ref.get()).data().deliverySequence,2);
  assert.equal((await ref.get()).data().reminderCount,2);
  await functions.remind.run({});
  assert.equal((await ref.get()).data().deliverySequence,2);
  await ref.update({remindedAt:Date.now()-16*60000});
  await functions.remind.run({});
  assert.equal((await ref.get()).data().deliverySequence,3);
  await ref.update({state:'DONE',remindedAt:Date.now()-16*60000});
  await functions.remind.run({});
  assert.equal((await ref.get()).data().deliverySequence,3);
  // Reconcile an old estimated label against a recorded Stage 1 bag count.
  await farm.collection('rcn_quality_batches').doc('123').set({id:123});
  await farm.collection('processing_stage_records').doc('intake').set({
    batchId:'123',stage:1,stageDataJson:'{"Bag count":25}'});
  const part=farm.collection('warehouse_notification_events').doc('old-part');
  await part.set({state:'OPEN',type:'PUTAWAY',unit:'bags',batchId:123,partIndex:2,totalParts:2,
    units:12,kg:960,estimatedUnits:true,planVersion:2,createdAt:Date.now()});
  await functions.remind.run({});
  assert.equal((await part.get()).data().estimatedUnits,false);
  assert.equal((await part.get()).data().units,12);
  console.log('Reminder scheduler emulator checks passed');
}
main().then(()=>process.exit(0)).catch(e=>{console.error(e);process.exit(1);});

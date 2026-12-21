// Focused emulator test of the deployed handlers. No production writes or FCM.
const assert=require('node:assert/strict');
if(!process.env.FIRESTORE_EMULATOR_HOST)throw Error('Local Firestore emulator required');
const {getFirestore}=require('firebase-admin/firestore');
process.env.GCLOUD_PROJECT='demo-afrinuts-warehouse';
const handlers=require('./index'), db=getFirestore(), D=require('./domain');
async function main(){
  const f=db.collection('farms').doc('6464'), trigger='intake:123:0';
  const batch={id:6464,inspectionDate:123,weightKg:2000,batchNumber:'LOT-CONV-646464'};
  await f.collection('rcn_quality_batches').doc('6464').set(batch);
  const events=f.collection('warehouse_notification_events');
  const first=events.doc(D.key(trigger,'6464',1)), second=events.doc(D.key(trigger,'6464',2));
  await first.set({batchId:6464,type:'PUTAWAY',state:'OPEN',zone:'RCN',partIndex:1,to:'RCN-A-01-1'});
  await second.set({batchId:'6464',type:'PUTAWAY',state:'OPEN',zone:'RCN',partIndex:2,to:'RCN-A-02-1'});
  const part=f.collection('warehouse_parts').doc('part-1');
  await part.set({batchId:6464,partIndex:1,code:'RCN-A-01-1',confirmed:true,confirmedBy:'Driver',confirmedAt:12345});
  await handlers.plan.run({params:{farmId:'6464'},data:{after:await part.get()}});
  assert.equal((await first.get()).data().state,'DONE');
  assert.equal((await second.get()).data().state,'OPEN');
  await f.collection('warehouse_locations').doc('RCN-A-02-1').set({zone:'RCN'});
  await handlers.move.run({params:{farmId:'6464'},data:{data:()=>({
    batchId:6464,toCode:'RCN-A-02-1',reason:'Split putaway · 2 of 2 · 7 bags',movedBy:'Driver',movedAt:12346
  })}});
  assert.equal((await second.get()).data().state,'DONE');
  await handlers.plan.run({params:{farmId:'6464'},data:{after:await part.get()}});
  assert.equal((await first.get()).data().confirmedAt,12345);
  console.log('Putaway confirmation and mixed batch IDs passed');
}
main().then(()=>db.terminate()).catch(e=>{console.error(e);process.exitCode=1;return db.terminate();});

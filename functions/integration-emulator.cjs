const assert=require('node:assert/strict');
const {initializeApp}=require('firebase-admin/app');
const {getFirestore}=require('firebase-admin/firestore');
if(!process.env.FIRESTORE_EMULATOR_HOST)throw Error('Local Firestore emulator required');
initializeApp({projectId:'demo-afrinuts-warehouse'});
const db=getFirestore(),f=db.collection('farms').doc('77777'),events=f.collection('warehouse_notification_events');
const sleep=ms=>new Promise(r=>setTimeout(r,ms));
async function waitFor(fn,label){
  for(let i=0;i<100;i++){const v=await fn();if(v)return v;await sleep(300);}
  throw Error('Timed out: '+label);
}
async function eventFor(id){const s=await events.where('batchId','==',id).get();return s.docs.map(d=>({ref:d.ref,...d.data()}));}
async function main(){
  const bins=f.collection('warehouse_locations');
  await bins.doc('RCN-A-01-1').set({code:'RCN-A-01-1',zone:'RCN',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:null,status:'available'});
  const rcn=f.collection('rcn_quality_batches');
  const b={id:101,batchNumber:'LOT-101',sourceType:'COOPERATIVE',qualityGrade:'STANDARD',inspectionDate:123,
    korGPerKg:400,weightKg:900};
  await rcn.doc('101').set(b);
  const first=await waitFor(async()=> (await eventFor(101)).find(e=>e.to==='RCN-A-01-1'&&e.state==='OPEN'),'intake event');
  assert.equal(first.to,'RCN-A-01-1',JSON.stringify(first, (k,v)=>k==='ref'?undefined:v));assert.equal(first.state,'OPEN');
  await rcn.doc('101').update({updatedAt:Date.now()});
  await sleep(1000);assert.equal((await eventFor(101)).length,1);
  await bins.doc('RCN-A-02-1').set({code:'RCN-A-02-1',zone:'RCN',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:null});
  await f.collection('location_moves').doc('move1').set({batchId:101,fromCode:null,toCode:'RCN-A-02-1',
    reason:'Supervisor override — directed putaway',movedBy:'Supervisor',movedAt:Date.now()});
  await waitFor(async()=> (await first.ref.get()).data().state==='DONE','putaway confirmation');
  const p=f.collection('warehouse_processing_picks').doc('request-1');
  await p.set({requestId:'request',batchId:101,partIndex:1,totalParts:1,bags:12,kg:900,
    sourceBin:'RCN-A-01-1',stagingBin:null,status:'BLOCKED',requestedBy:'Supervisor'});
  const pick=await waitFor(async()=> (await eventFor(101)).find(e=>e.type==='PICK'),'blocked processing pick');
  assert.equal(pick.blocked,true);
  await p.update({status:'PENDING',stagingBin:'STG-A-01-1'});
  await waitFor(async()=> (await pick.ref.get()).data().state==='DONE','blocked pick closed');
  const readyPick=await waitFor(async()=> (await eventFor(101)).find(e=>e.type==='PICK'&&!e.blocked&&e.state==='OPEN'),'ready pick');
  await p.update({status:'CONFIRMED',confirmedBy:'Driver',confirmedAt:Date.now()});
  await waitFor(async()=> (await readyPick.ref.get()).data().state==='DONE','pick confirmation');
  // Farm OS keeps packed lots in rcn_quality_batches, with the same lot ID.
  await bins.doc('FIN-RCN-01-1').set({code:'FIN-RCN-01-1',bay:'RCN-F',zone:'FINISHED',programmeRestriction:'ORG',capacityKg:1500,currentBatchId:null});
  await bins.doc('HELD-RCN-01-1').set({code:'HELD-RCN-01-1',bay:'RCN-H',zone:'HELD',programmeRestriction:'ORG',capacityKg:1500,currentBatchId:null});
  for(const [id,verdict,zone,code] of [[108,'PASS','FINISHED','FIN-RCN-01-1'],[109,'FAIL','HELD','HELD-RCN-01-1']]){
    const lot=rcn.doc(String(id));
    await lot.set({id,farmId:77777,productType:'RCN',batchNumber:'LOT-ORG-'+id,weightKg:2000});
    await f.collection('processing_stage_records').doc('pack-'+id).set({batchId:String(id),stage:9,
      outputWeightKg:530,stageDataJson:'{"Carton count":12}'});
    await lot.update({kernelQcVerdict:verdict,kernelQcDate:Date.now(),kernelQcBy:'QC'});
    const event=await waitFor(async()=> (await eventFor(id)).find(e=>e.type==='PUTAWAY'&&e.state==='OPEN'),'RCN kernel '+verdict);
    assert.equal(event.zone,zone);assert.equal(event.to,code);assert.equal(event.kg,530);
    assert.equal(event.recipientRole,'FORKLIFT_OPERATOR');assert.equal(event.blocked,false);
    await lot.update({updatedAt:Date.now()});
    await sleep(500);assert.equal((await eventFor(id)).length,1);
    await f.collection('location_moves').doc('kernel-confirm-'+id).set({batchId:id,fromCode:null,
      toCode:code,reason:'Directed putaway — proposed bin accepted (no override)',movedBy:'Driver',movedAt:Date.now()});
    await waitFor(async()=> (await event.ref.get()).data().state==='DONE','kernel putaway confirmation');
  }
  const combined=rcn.doc('110');
  await combined.set({id:110,farmId:77777,productType:'RCN',batchNumber:'LOT-ORG-110',weightKg:2000});
  await f.collection('processing_stage_records').doc('pack-110').set({batchId:'110',stage:9,outputWeightKg:530});
  await combined.update({inspectionDate:123,korGPerKg:400,qualityGrade:'STANDARD',kernelQcDate:456,kernelQcVerdict:'PASS'});
  await waitFor(async()=> (await eventFor(110))[0],'combined QC');
  await sleep(700);
  const combinedEvents=await eventFor(110);
  assert.equal(combinedEvents.length,1);assert.ok(combinedEvents[0].trigger.startsWith('kernel:'));
  const kernel=f.collection('kernel_quality_batches');
  await f.collection('processing_stage_records').doc('pack').set({batchId:'102',stage:9,outputWeightKg:1590,stageDataJson:'{"Carton count":72}'});
  await kernel.doc('102').set({...b,productType:'KERNEL',id:102,batchNumber:'LOT-102',kernelQcVerdict:'PASS',kernelQcDate:456,kernelOutputKg:1590});
  const pack=await waitFor(async()=> (await eventFor(102))[0],'kernel QC event');
  assert.equal(pack.blocked,true);assert.equal(pack.units,72);assert.equal(pack.unit,'cartons');
  await bins.doc('FIN-A-01-1').set({code:'FIN-A-01-1',zone:'FINISHED',programmeRestriction:'CONV',capacityKg:2000,currentBatchId:null,status:'available'});
  await waitFor(async()=> (await pack.ref.get()).data().state==='DONE','blocked pack closed');
  const readyPack=await waitFor(async()=> (await eventFor(102)).find(e=>!e.blocked&&e.state==='OPEN'),'newly available bin');
  assert.equal(readyPack.to,'FIN-A-01-1');
  await bins.doc('FIN-A-02-1').set({code:'FIN-A-02-1',bay:'A',zone:'FINISHED',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:null,status:'available'});
  // The first FIN bin remains reserved by the preceding open putaway.
  await bins.doc('FIN-A-03-1').set({code:'FIN-A-03-1',bay:'A',zone:'FINISHED',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:null,status:'available'});
  await kernel.doc('107').set({...b,productType:'KERNEL',id:107,batchNumber:'LOT-107',kernelQcVerdict:'PASS',kernelQcDate:555,kernelOutputKg:2800});
  const split=await waitFor(async()=>{const e=await eventFor(107);return e.length===2?e:null;},'split proposals');
  assert.equal(split.reduce((n,e)=>n+e.kg,0),2800);
  assert.ok(split.every(e=>e.to && e.totalParts===2 && !e.blocked));
  // A confirmed part closes only its own event even if the move has not synced.
  const splitParts=f.collection('warehouse_parts');
  for(const part of split.sort((a,b)=>a.partIndex-b.partIndex)){
    await splitParts.doc('confirm-107-'+part.partIndex).set({batchId:107,partIndex:part.partIndex,
      totalParts:2,code:part.to,confirmed:true,confirmedBy:'Driver',confirmedAt:Date.now()});
    await waitFor(async()=> (await part.ref.get()).data().state==='DONE','confirmed split part');
    if(part.partIndex===1)assert.equal((await split[1].ref.get()).data().state,'OPEN');
  }

  await kernel.doc('104').set({...b,productType:'KERNEL',id:104,batchNumber:'LOT-104',kernelQcVerdict:'FAIL',kernelQcDate:789,kernelOutputKg:500});
  const fail=await waitFor(async()=> (await eventFor(104))[0],'failed kernel QC');
  assert.equal(fail.zone,'HELD');assert.equal(fail.blocked,true);
  await bins.doc('HELD-A-01-1').set({code:'HELD-A-01-1',zone:'HELD',capacityKg:1500,currentBatchId:105,status:'available'});
  await f.collection('processing_stage_records').doc('dispose').set({id:'dispose',batchId:'105',stage:9,
    correctionsJson:JSON.stringify([{event:'DISPOSED',when:1000,reason:'Failure',who:'CEO'}])});
  await kernel.doc('105').set({...b,productType:'KERNEL',id:105,batchNumber:'LOT-105',kernelQcVerdict:'FAIL',kernelQcDate:789,kernelOutputKg:500});
  // Re-write after the batch exists, as happens when disposal is recorded.
  await f.collection('processing_stage_records').doc('dispose').update({correctionsJson:JSON.stringify([{event:'DISPOSED',when:1001,reason:'Failure',who:'CEO'}])});
  const exit=await waitFor(async()=> (await eventFor(105)).find(e=>e.type==='EXIT'),'disposal exit');
  assert.equal(exit.from,'HELD-A-01-1');
  await bins.doc('FIN-B-01-1').set({code:'FIN-B-01-1',zone:'FINISHED',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:106});
  await bins.doc('DSP-A-01-1').set({code:'DSP-A-01-1',zone:'DISPATCH',programmeRestriction:'ANY',capacityKg:2000,currentBatchId:null});
  await kernel.doc('106').set({...b,productType:'KERNEL',id:106,batchNumber:'LOT-106',kernelQcVerdict:'PASS',kernelQcDate:456,kernelOutputKg:0});
  await f.collection('processing_stage_records').doc('pack-106').set({batchId:'106',stage:9,
    outputWeightKg:530,stageDataJson:'{"Carton count":24}'});
  await f.collection('sale_offers').doc('offer').set({status:'ACCEPTED',buyerId:'buyer',batchIds:['LOT-106'],offerNumber:'SO-1'});
  await f.collection('buyers').doc('buyer').set({companyName:'Buyer',allowedBatchIds:['LOT-106'],
    auditTrail:[{action:'pending_assign_approved',payload:{kind:'batch',mode:'add',items:['LOT-106']}}]});
  const sale=await waitFor(async()=> (await eventFor(106)).find(e=>e.type==='DISPATCH'),'approved sale');
  assert.equal(sale.from,'FIN-B-01-1');assert.equal(sale.buyer,'Buyer');
  assert.equal(sale.to,'DSP-A-01-1');assert.equal(sale.recipientRole,'FORKLIFT_OPERATOR');
  assert.equal(sale.kg,530);assert.equal(sale.units,24);
  await bins.doc('FIN-C-01-1').set({code:'FIN-C-01-1',zone:'FINISHED',programmeRestriction:'CONV',capacityKg:1500,currentBatchId:111});
  await rcn.doc('111').set({...b,id:111,batchNumber:'LOT-CONV-111',kernelOutputKg:530});
  await f.collection('sale_offers').doc('offer-blocked').set({status:'ACCEPTED',buyerId:'buyer-blocked',batchIds:['LOT-CONV-111']});
  await f.collection('buyers').doc('buyer-blocked').set({companyName:'Buyer',allowedBatchIds:['LOT-CONV-111'],
    auditTrail:[{action:'pending_assign_approved',payload:{kind:'batch',mode:'add',items:['LOT-CONV-111']}}]});
  await sleep(1200);
  assert.equal((await eventFor(111)).filter(e=>e.type==='DISPATCH').length,0);
  await rcn.doc('111').update({kernelQcVerdict:'FAIL',kernelQcDate:Date.now()});
  await sleep(1000);
  assert.equal((await eventFor(111)).filter(e=>e.type==='DISPATCH').length,0);
  await bins.doc('DSP-A-01-1').update({currentBatchId:106});
  await rcn.doc('111').update({kernelQcVerdict:'PASS',kernelQcDate:Date.now()});
  await f.collection('buyers').doc('buyer-blocked').update({testRefresh:true});
  await f.collection('sale_offers').doc('offer-blocked').update({status:'DRAFT'});
  await f.collection('sale_offers').doc('offer-blocked').update({status:'ACCEPTED'});
  const blockedSale=await waitFor(async()=> (await eventFor(111)).find(e=>e.type==='DISPATCH'),'no dispatch bin');
  assert.equal(blockedSale.blocked,true);assert.equal(blockedSale.buyerId,'buyer-blocked');
  await bins.doc('DSP-C-01-1').set({code:'DSP-C-01-1',zone:'DISPATCH',programmeRestriction:'ANY',capacityKg:2000,currentBatchId:null});
  await waitFor(async()=> (await blockedSale.ref.get()).data().state==='DONE','blocked dispatch closed');
  const unblocked=await waitFor(async()=> (await eventFor(111)).find(e=>e.type==='DISPATCH'&&!e.blocked&&e.state==='OPEN'),'dispatch unblocked');
  assert.equal(unblocked.buyerId,'buyer-blocked');assert.equal(unblocked.to,'DSP-C-01-1');

  await f.collection('location_moves').doc('dispatch-pick').set({batchId:106,fromCode:'FIN-B-01-1',toCode:'DSP-A-01-1',reason:'Dispatch pick',movedBy:'Driver',movedAt:Date.now()});
  await waitFor(async()=> (await sale.ref.get()).data().state==='DONE','dispatch pick confirmation');
  console.log('Warehouse trigger integration passed');
}
main().then(()=>process.exit(0)).catch(e=>{console.error(e);process.exit(1);});

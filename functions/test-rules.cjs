// Run only against the local Firestore emulator.
const assert=require('node:assert/strict');
const host=process.env.FIRESTORE_EMULATOR_HOST;
if(!host)throw Error('FIRESTORE_EMULATOR_HOST is required');
const project='demo-afrinuts-warehouse';
const base='http://'+host+'/v1/projects/'+project+'/databases/(default)/documents/';
const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
function auth(uid){return enc({alg:'none',typ:'JWT'})+'.'+enc({aud:project,iss:'https://securetoken.google.com/'+project,
  sub:uid,user_id:uid,iat:Math.floor(Date.now()/1000),exp:Math.floor(Date.now()/1000)+3600,
  firebase:{sign_in_provider:'custom',identities:{}}})+'.';}
const value=x=>x===null?{nullValue:null}:Array.isArray(x)?{arrayValue:{values:x.map(value)}}:typeof x==='boolean'?{booleanValue:x}:typeof x==='number'?{integerValue:String(x)}:{stringValue:x};
async function put(path,fields,token){
  return fetch(base+path,{method:'PATCH',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    body:JSON.stringify({fields:Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,value(v)]))})});
}
async function get(path,token){return fetch(base+path,{headers:{Authorization:'Bearer '+token}});}
async function main(){
  await put('users/qc',{role:'QC_OFFICER',farmId:1,isActive:true},'owner');
  await put('users/field',{role:'FIELD_OFFICER',farmId:1,isActive:true},'owner');
  await put('users/otherfield',{role:'FIELD_OFFICER',farmId:2,isActive:true},'owner');
  const delivery={id:9001,farmId:1,supplierId:14,productType:'RCN',weightKg:1440,batchNumber:'Madinani-test'};
  const deliveryPath='farms/1/rcn_quality_batches/9001';
  assert.equal((await put(deliveryPath,delivery,auth('field'))).status,200,'field creates RCN');
  assert.equal((await get(deliveryPath,auth('qc'))).status,200,'QC reads delivery');
  assert.equal((await put(deliveryPath,{...delivery,weightKg:1500},auth('field'))).status,403,'field cannot update');
  assert.equal((await put('farms/1/rcn_quality_batches/9002',delivery,auth('otherfield'))).status,403,'cross farm denied');
  assert.equal((await put('farms/1/rcn_quality_batches/9003',{...delivery,productType:'KERNEL'},auth('field'))).status,403);
  assert.equal((await put('farms/1/kernel_quality_batches/9004',delivery,auth('field'))).status,403);
  assert.equal((await put('farms/1/suppliers/14',{name:'Madinani'},'owner')).status,200);
  assert.equal((await put('farms/1/suppliers/14',{name:'changed'},auth('field'))).status,403);
  await put('users/driver',{role:'FORKLIFT_OPERATOR',farmId:1,isActive:true},'owner');
  await put('users/supervisor',{role:'SUPERVISOR',farmId:1,isActive:true},'owner');
  await put('users/operator',{role:'OPERATOR',farmId:1,isActive:true},'owner');
  const activationPath='farms/1/suppliers/15';
  await put(activationPath,{status:'PENDING',isActive:false,updatedAt:1,name:'Madinani'},'owner');
  assert.equal((await put(activationPath,{status:'ACTIVE',isActive:true,updatedAt:2,name:'Madinani'},auth('field'))).status,200,'first delivery activates supplier');
  assert.equal((await put(activationPath,{status:'ACTIVE',isActive:true,updatedAt:3,name:'changed'},auth('field'))).status,403,'no general supplier edit');
  assert.equal((await put(activationPath,{status:'PENDING',isActive:false,updatedAt:3,name:'Madinani'},auth('field'))).status,403,'no reverse transition');
  const deleteAttempt=await fetch(base+activationPath,{method:'DELETE',headers:{Authorization:'Bearer '+auth('field')}});
  assert.equal(deleteAttempt.status,403,'no supplier delete');
  const intakePath='farms/1/rcn_quality_batches/9100';
  const original={id:9100,farmId:1,supplierId:14,productType:'RCN',batchNumber:'QC-test',weightKg:2000,inspectionDate:0,intakeGrade:'STANDARD'};
  const graded={...original,inspectionDate:10,korGPerKg:280,intakeGrade:'PREMIUM',qualityGrade:'PREMIUM'};
  await put(intakePath,original,'owner');
  assert.equal((await put(intakePath,graded,auth('qc'))).status,200,'QC intake');
  assert.equal((await put(intakePath,{...graded,weightKg:2100},auth('qc'))).status,403,'QC weight denied');
  assert.equal((await put(intakePath,{...graded,supplierId:15},auth('qc'))).status,403,'QC supplier denied');
  assert.equal((await put(intakePath,{...graded,qualityGrade:'STANDARD'},auth('field'))).status,403,'FO update denied');
  assert.equal((await fetch(base+intakePath,{method:'DELETE',headers:{Authorization:'Bearer '+auth('qc')}})).status,403,'QC delete denied');
  const trace={id:9101,farmId:1,qualityBatchId:9100,supplierId:14,batchNumber:'QC-test',qualityGrade:'Premium',rawWeightKg:2000,pricePerKg:0,totalAmount:0};
  assert.equal((await put('farms/1/batch_traceability/9101',trace,auth('qc'))).status,200,'QC linked trace');
  assert.equal((await put('farms/1/batch_traceability/9101',{...trace,rawWeightKg:3000},auth('qc'))).status,403,'QC trace update denied');
  assert.equal((await put('farms/2/batch_traceability/9102',{...trace,id:9102,farmId:2},auth('qc'))).status,403,'cross farm trace denied');
  const packedPath='farms/1/rcn_quality_batches/9150';
  const packed={id:9150,farmId:1,productType:'RCN',weightKg:2000,batchNumber:'LOT-9150',kernelQcDate:0};
  await put(packedPath,packed,'owner');
  const kernelQc={...packed,kernelQcDate:123,kernelQcBy:'QC',kernelQcVerdict:'PASS'};
  assert.equal((await put(packedPath,kernelQc,auth('qc'))).status,200,'QC records kernel verdict on RCN lot');
  assert.equal((await put(packedPath,{...kernelQc,weightKg:3000},auth('qc'))).status,403,'QC cannot change intake weight');
  assert.equal((await put(packedPath,{...kernelQc,kernelQcVerdict:'INVALID'},auth('qc'))).status,403);
  assert.equal((await put(packedPath,{...kernelQc,kernelQcVerdict:'FAIL'},auth('driver'))).status,403);
  for(const collection of ['rcn_quality_batches','kernel_quality_batches','processing_stage_records']){
    await put('farms/1/'+collection+'/sample',{farmId:1,stage:2},'owner');
    await put('farms/2/'+collection+'/sample',{farmId:2,stage:2},'owner');
    for(const uid of ['driver','operator','qc','supervisor']){
      assert.equal((await get('farms/1/'+collection,auth(uid))).status,200,collection+' list '+uid);
      assert.equal((await get('farms/2/'+collection+'/sample',auth(uid))).status,403,collection+' cross-farm '+uid);
    }
    assert.equal((await put('farms/1/'+collection+'/unauthorized',{farmId:1},auth('driver'))).status,403);
  }
  await put('farms/1/warehouse_notification_events/e',{state:'OPEN',supervisorVisible:false,seenAt:0},'owner');
  const token={uid:'driver',farmId:'1',role:'FORKLIFT_OPERATOR',installationId:'device',token:'test-token',updatedAt:1};
  assert.equal((await put('farms/1/warehouse_push_tokens/driver_device',token,auth('driver'))).status,200);
  assert.equal((await put('farms/1/warehouse_push_tokens/driver_device',token,auth('qc'))).status,403);
  assert.equal((await put('farms/2/warehouse_push_tokens/driver_device',{...token,farmId:'2'},auth('driver'))).status,403);
  assert.equal((await get('farms/1/warehouse_notification_events/e',auth('driver'))).status,200);
  assert.equal((await get('farms/1/warehouse_notification_events/e',auth('supervisor'))).status,200,'supervisor reads open directed tasks');
  await put('farms/1/warehouse_notification_events/closed',{state:'DONE',supervisorVisible:false},'owner');
  await put('farms/2/warehouse_notification_events/other',{state:'OPEN',supervisorVisible:false},'owner');
  assert.equal((await get('farms/1/warehouse_notification_events/closed',auth('supervisor'))).status,403,'closed non-visible event remains restricted');
  const openQuery=await fetch(base+'farms/1:runQuery',{
    method:'POST',headers:{Authorization:'Bearer '+auth('supervisor'),'Content-Type':'application/json'},
    body:JSON.stringify({structuredQuery:{from:[{collectionId:'warehouse_notification_events'}],
      where:{fieldFilter:{field:{fieldPath:'state'},op:'EQUAL',value:{stringValue:'OPEN'}}}}})});
  assert.equal(openQuery.status,200,'supervisor may query open tasks');
  assert.equal((await get('farms/2/warehouse_notification_events/other',auth('supervisor'))).status,403,'cross-farm denied');
  assert.equal((await get('farms/1/warehouse_notification_events/e',auth('qc'))).status,403);
  const update=await fetch(base+'farms/1/warehouse_notification_events/e?updateMask.fieldPaths=seenAt&updateMask.fieldPaths=seenBy',{
    method:'PATCH',headers:{Authorization:'Bearer '+auth('driver'),'Content-Type':'application/json'},
    body:JSON.stringify({fields:{seenAt:{integerValue:'2'},seenBy:{stringValue:'driver'}}})});
  assert.equal(update.status,200);
  const bad=await fetch(base+'farms/1/warehouse_notification_events/e?updateMask.fieldPaths=state',{
    method:'PATCH',headers:{Authorization:'Bearer '+auth('driver'),'Content-Type':'application/json'},
    body:JSON.stringify({fields:{state:{stringValue:'DONE'}}})});
  assert.equal(bad.status,403);
  const staging='farms/1/warehouse_notification_events/fix67-staging';
  const ready={type:'STAGING_READY',state:'OPEN',ready:true,supervisorVisible:true};
  await put(staging,ready,'owner');
  const acknowledged={...ready,state:'ACKNOWLEDGED',acknowledgedBy:'supervisor',acknowledgedAt:123};
  assert.equal((await put(staging,acknowledged,auth('driver'))).status,403,'driver cannot acknowledge staging');
  assert.equal((await put(staging,{...acknowledged,ready:false},auth('supervisor'))).status,403,'cannot alter readiness');
  await put(staging,{...ready,ready:false},'owner');
  assert.equal((await put(staging,acknowledged,auth('supervisor'))).status,403,'partial staging cannot be acknowledged');
  await put(staging,ready,'owner');
  assert.equal((await put(staging,acknowledged,auth('supervisor'))).status,200,'supervisor acknowledges ready staging');
  await put('farms/2/warehouse_notification_events/fix67-staging',ready,'owner');
  assert.equal((await put('farms/2/warehouse_notification_events/fix67-staging',acknowledged,auth('supervisor'))).status,403,'cross-farm acknowledgment denied');
  await put('users/realowner',{name:'Hamza Sangare',role:'OWNER',farmId:1,isActive:true},'owner');
  await put('users/ceo',{role:'CEO',farmId:1,isActive:true},'owner');
  await put('users/manager',{role:'MANAGER',farmId:1,isActive:true},'owner');
  await put('users/ndc',{role:'MANAGER',farmId:1,isActive:true,businessRoles:['NDC_MANAGER']},'owner');
  await put('users/farmdirector',{role:'MANAGER',farmId:1,isActive:true,businessRoles:['FARM_DIRECTOR']},'owner');
  const notice='farms/1/warehouse_notification_events/fix58-open';
  await put(notice,{state:'OPEN',type:'PUTAWAY'},'owner');
  await put('farms/2/warehouse_notification_events/fix58-open',{state:'OPEN',type:'PUTAWAY'},'owner');
  await put('farms/1/warehouse_notification_events/fix58-done',{state:'DONE',type:'PUTAWAY'},'owner');
  assert.equal((await get(notice,auth('ndc'))).status,200,'NDC reads farm open task');
  assert.equal((await get(notice,auth('farmdirector'))).status,403,'farm director cannot read task');
  assert.equal((await get('farms/2/warehouse_notification_events/fix58-open',auth('ndc'))).status,403,'cross farm denied');
  assert.equal((await get('farms/1/warehouse_notification_events/fix58-done',auth('ndc'))).status,403,'closed task denied');
  assert.equal((await put(notice,{state:'DONE',type:'PUTAWAY'},auth('ndc'))).status,403,'NDC cannot modify event');
  const bin={code:'RCN-O99-01-1',status:'Empty',capacityKg:1440};
  assert.equal((await put('farms/1/warehouse_locations/fix58',bin,auth('ndc'))).status,200,'NDC setup own farm');
  assert.equal((await put('farms/2/warehouse_locations/fix58',bin,auth('ndc'))).status,403,'NDC setup cross farm denied');
  assert.equal((await put('farms/1/warehouse_locations/denied58',bin,auth('farmdirector'))).status,403,'other manager setup denied');
  assert.equal((await put('farms/1/warehouse_parts/fix58',{batchId:1,kg:1440},auth('ndc'))).status,200,'NDC confirmation own farm');
  assert.equal((await put('farms/2/warehouse_parts/fix58',{batchId:1,kg:1440},auth('ndc'))).status,403,'NDC confirmation cross farm denied');
  assert.equal((await put('farms/1/warehouse_parts/denied58',{batchId:1,kg:1440},auth('farmdirector'))).status,403,'other manager confirmation denied');
  const downtime={id:'fix58',farmId:1,stage:6,machineId:'builtin-6',machineName:'Humidifier',
    createdById:'ndc',revision:1,cause:'Power',minutes:15,date:1,shift:'Shift A',note:'test'};
  assert.equal((await put('farms/1/machine_downtimes/fix58',downtime,auth('ndc'))).status,200,'NDC downtime own farm');
  assert.equal((await put('farms/2/machine_downtimes/fix58',{...downtime,farmId:2},auth('ndc'))).status,403,'NDC downtime cross farm denied');
  assert.equal((await put('farms/1/machine_downtimes/farmdirector',{...downtime,id:'farmdirector',createdById:'farmdirector'},auth('farmdirector'))).status,403,'other manager downtime denied');
  assert.equal((await put('farms/1/processing_stage_records/fix58',{stage:6},auth('ndc'))).status,403,'NDC cannot record stage');
  assert.equal((await put('farms/1/plant_machines/fix58',{stage:6},auth('ndc'))).status,403,'NDC cannot manage machines');
  const requestId='12345678-1234-1234-1234-123456789abc';
  const pickId=requestId+'-1';
  const pick={id:pickId,requestId,farmId:1,batchId:9100,partIndex:1,totalParts:2,bags:10,kg:500,
    sourceBin:'RCN-A',stagingBin:'STAGING-A',status:'PENDING',plantLine:1,confirmedAt:0,confirmedById:null};
  const pickPath='farms/1/warehouse_processing_picks/'+pickId;
  for(const uid of ['supervisor','ndc']){
    assert.equal((await put(pickPath,{...pick,requestedById:uid},auth(uid))).status,200,'send as '+uid);
    assert.equal((await fetch(base+pickPath,{method:'DELETE',headers:{Authorization:'Bearer '+auth(uid)}})).status,403);
    await fetch(base+pickPath,{method:'DELETE',headers:{Authorization:'Bearer owner'}});
  }
  assert.equal((await put(pickPath,{...pick,requestedById:'operator'},auth('operator'))).status,403,'operator cannot send');
  assert.equal((await put(pickPath,{...pick,requestedById:'supervisor',plantLine:2},auth('supervisor'))).status,403,'unsupported line denied');
  assert.equal((await put('farms/1/processing_stage_records/supervisor-stage',
    {id:'supervisor-stage',batchId:'9100',stage:2,operatorId:'supervisor',inputWeightKg:500,outputWeightKg:500},auth('supervisor'))).status,403,'supervisor cannot record stages');
  const cancelPath='farms/1/rcn_quality_batches/9200';
  const live={id:9200,farmId:1,productType:'RCN',weightKg:2000,locationCode:'',kernelQcDate:0,kernelOutputKg:0};
  const pending={...live,batchStatus:'CANCEL_PENDING',cancelledBy:'realowner',cancelRequestedAt:10,
    cancelledAt:0,cancelReason:'Duplicate delivery',updatedAt:10};
  await put(cancelPath,live,'owner');
  for(const uid of ['manager','qc','field','supervisor','driver','ceo'])
    assert.equal((await put(cancelPath,pending,auth(uid))).status,403,'cannot request as '+uid);
  assert.equal((await put(cancelPath,{...pending,cancelReason:''},auth('realowner'))).status,403);
  assert.equal((await put(cancelPath,{...pending,batchStatus:'CANCELLED'},auth('realowner'))).status,403);
  assert.equal((await put(cancelPath,{...pending,cancelledByName:'Someone else'},auth('realowner'))).status,403,'spoofed name denied');
  assert.equal((await put(cancelPath,{...pending,cancelledByRole:'CEO'},auth('realowner'))).status,403,'spoofed role denied');
  assert.equal((await put(cancelPath,{...pending,cancelledByName:'Hamza Sangare',cancelledByRole:'OWNER'},auth('realowner'))).status,200,'owner snapshot accepted');
  assert.equal((await put(cancelPath,live,auth('realowner'))).status,403,'cannot undo pending cancellation');
  assert.equal((await fetch(base+cancelPath,{method:'DELETE',headers:{Authorization:'Bearer '+auth('realowner')}})).status,403);
  await put('farms/1/rcn_quality_batches/9201',{...live,id:9201,locationCode:'RCN-C01-01-1'},'owner');
  assert.equal((await put('farms/1/rcn_quality_batches/9201',{...pending,id:9201,locationCode:'RCN-C01-01-1'},auth('realowner'))).status,403,'occupied denied');
  console.log('Delivery, supplier activation, warehouse and cancellation rules passed');
}
main().catch(e=>{console.error(e);process.exitCode=1;});

// Run only against the local Firestore emulator.
const assert=require('node:assert/strict');
let assertionCount=0;
const strictEqual=assert.equal.bind(assert);
assert.equal=(...args)=>{assertionCount++;return strictEqual(...args);};
const host=process.env.FIRESTORE_EMULATOR_HOST;
if(!host)throw Error('FIRESTORE_EMULATOR_HOST is required');
const project='demo-afrinuts-warehouse';
const base='http://'+host+'/v1/projects/'+project+'/databases/(default)/documents/';
const enc=x=>Buffer.from(JSON.stringify(x)).toString('base64url');
function auth(uid){return enc({alg:'none',typ:'JWT'})+'.'+enc({aud:project,iss:'https://securetoken.google.com/'+project,
  sub:uid,user_id:uid,iat:Math.floor(Date.now()/1000),exp:Math.floor(Date.now()/1000)+3600,
  firebase:{sign_in_provider:'custom',identities:{}}})+'.';}
const value=x=>x===null?{nullValue:null}:Array.isArray(x)?{arrayValue:{values:x.map(value)}}:typeof x==='boolean'?{booleanValue:x}:typeof x==='number'?(Number.isInteger(x)?{integerValue:String(x)}:{doubleValue:x}):x&&typeof x==='object'?{mapValue:{fields:Object.fromEntries(Object.entries(x).map(([k,v])=>[k,value(v)]))}}:{stringValue:x};
async function put(path,fields,token){
  return fetch(base+path,{method:'PATCH',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    body:JSON.stringify({fields:Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,value(v)]))})});
}
async function patchFields(path,fields,token){
  const mask=Object.keys(fields).map(key=>'updateMask.fieldPaths='+encodeURIComponent(key)).join('&');
  return fetch(base+path+'?'+mask,{method:'PATCH',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    body:JSON.stringify({fields:Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,value(v)]))})});
}
async function commitBatch(writes,token){
  const documents=writes.map(([path,fields])=>({update:{name:`projects/${project}/databases/(default)/documents/${path}`,
    fields:Object.fromEntries(Object.entries(fields).map(([k,v])=>[k,value(v)]))}}));
  return fetch(`http://${host}/v1/projects/${project}/databases/(default)/documents:commit`,{
    method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},body:JSON.stringify({writes:documents})});
}
async function get(path,token){return fetch(base+path,{headers:{Authorization:'Bearer '+token}});}
async function remove(path,token){return fetch(base+path,{method:'DELETE',headers:{Authorization:'Bearer '+token}});}
async function list(collection,token){
  return fetch(base+'farms/1:runQuery',{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    body:JSON.stringify({structuredQuery:{from:[{collectionId:collection}]}})});
}
async function listWhere(collection,field,expected,token){
  return fetch(base+'farms/1:runQuery',{method:'POST',headers:{Authorization:'Bearer '+token,'Content-Type':'application/json'},
    body:JSON.stringify({structuredQuery:{from:[{collectionId:collection}],where:{fieldFilter:{
      field:{fieldPath:field},op:'EQUAL',value:value(expected)}}}})});
}
async function main(){
  await put('users/owner',{role:'OWNER',farmId:1,isActive:true},'owner');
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
  await put('users/supervisor',{role:'SUPERVISOR',businessRoles:['NDC_SUPERVISOR'],farmId:'1',isActive:true},'owner');
  await put('users/operator',{role:'OPERATOR',farmId:1,isActive:true},'owner');
  const activationPath='farms/1/suppliers/15';
  await put(activationPath,{status:'PENDING',isActive:false,updatedAt:1,name:'Madinani'},'owner');
  assert.equal((await put(activationPath,{status:'ACTIVE',isActive:true,updatedAt:2,name:'Madinani'},auth('field'))).status,200,'first delivery activates supplier');
  assert.equal((await put(activationPath,{status:'ACTIVE',isActive:true,updatedAt:3,name:'changed'},auth('field'))).status,403,'no general supplier edit');
  assert.equal((await put(activationPath,{status:'PENDING',isActive:false,updatedAt:3,name:'Madinani'},auth('field'))).status,403,'no reverse transition');
  const deleteAttempt=await fetch(base+activationPath,{method:'DELETE',headers:{Authorization:'Bearer '+auth('field')}});
  assert.equal(deleteAttempt.status,403,'no supplier delete');
  await put('users/cfo',{role:'MANAGER',businessRoles:['CFO'],farmId:1,isActive:true},'owner');
  const guidePath='farms/1/finance_settings/intake_prices';
  const guide={farmId:1,premium:480,standard:430,reject:320,season:'2027 campaign',effectiveFrom:'2027-01-01',updatedBy:'cfo',updatedAt:20};
  assert.equal((await put(guidePath,guide,auth('cfo'))).status,200,'chief can save shared dated season guide');
  assert.equal((await get(guidePath,auth('cfo'))).status,200,'chief can read shared season guide');
  assert.equal((await get(guidePath,auth('qc'))).status,403,'QC cannot read guide prices');
  assert.equal((await get(guidePath,auth('field'))).status,403,'Field cannot read guide prices');
  assert.equal((await get(guidePath,auth('supervisor'))).status,403,'Supervisor cannot read guide prices');
  assert.equal((await put('farms/2/finance_settings/intake_prices',{...guide,farmId:2},auth('cfo'))).status,403,'chief cannot write another farm guide');
  assert.equal((await get('farms/2/finance_settings/intake_prices',auth('cfo'))).status,403,'chief cannot read another farm guide');
  const priceAudit={id:'fix106-price-audit',farmId:1,kind:'INTAKE_PRICE_SET',batchId:9121,lotId:'QC-priced',
    previousPricePerKgFcfa:500,previousAmountFcfa:1000000,purchasePricePerKgFcfa:480,purchaseAmountFcfa:960000,
    reason:'Confirmed current farm gate price',actorUid:'cfo',actorName:'CFO',capacity:'CFO',createdAt:21};
  assert.equal((await put('farms/1/finance_settings_audit/fix106-price-audit',priceAudit,auth('cfo'))).status,200,'chief can append typed price audit');
  assert.equal((await get('farms/1/finance_settings_audit/fix106-price-audit',auth('qc'))).status,403,'QC cannot read purchase-price audit');
  assert.equal((await put('farms/1/finance_settings_audit/field-price-audit',{...priceAudit,id:'field-price-audit'},auth('field'))).status,403,'Field cannot create purchase-price audit');
  const intakePath='farms/1/rcn_quality_batches/9100';
  const original={id:9100,farmId:1,supplierId:14,productType:'RCN',batchNumber:'QC-test',weightKg:2000,inspectionDate:0,intakeGrade:'STANDARD'};
  // QC carries the stored actual price snapshot unchanged; unpriced is 0/0.
  const intakePayload={moistureContent:7.5,nutCountPerKg:190,defectiveRate:3.4,kernelRatio:28,
    qualityGrade:'PREMIUM',intakeGrade:'PREMIUM',intakeRcnQualityScore:90,qualityScore:90,rcnQualityScore:90,
    korGPerKg:280,korSampleGrams:100,korKernelGrams:28,mouldyRate:0.2,immatureRate:0.3,
    insectDamagedRate:0.4,shrivelledRate:0.5,foreignMatter:0,dryingMethod:'SUN',inspectionDate:10,
    inspectedBy:'qc',notes:'intake inspection',purchasePricePerKgFcfa:0,purchaseAmountFcfa:0,updatedAt:11};
  const graded={...original,...intakePayload};
  await put(intakePath,original,'owner');
  assert.equal((await put(intakePath,graded,auth('qc'))).status,200,'QC accepts Premium intake unpriced at 0/0');
  const pricedPath='farms/1/rcn_quality_batches/9121';
  const pricedOriginal={...original,id:9121,batchNumber:'QC-priced',purchasePricePerKgFcfa:500,purchaseAmountFcfa:1000000};
  await put(pricedPath,pricedOriginal,'owner');
  const pricedQc={...pricedOriginal,...intakePayload,purchasePricePerKgFcfa:500,purchaseAmountFcfa:1000000};
  assert.equal((await put(pricedPath,pricedQc,auth('qc'))).status,200,'QC preserves a chief typed price snapshot');
  assert.equal((await put(pricedPath,{...pricedQc,purchasePricePerKgFcfa:501,purchaseAmountFcfa:1002000},auth('qc'))).status,403,'QC cannot change a typed price');
  assert.equal((await put(pricedPath,{...pricedQc,purchaseAmountFcfa:999999},auth('qc'))).status,403,'QC cannot change a typed amount');
  assert.equal((await put(intakePath,{...graded,purchasePricePerKgFcfa:500,purchaseAmountFcfa:1000000},auth('qc'))).status,403,'QC cannot set a purchase price');
  assert.equal((await put(pricedPath,{...pricedQc,purchasePricePerKgFcfa:480,purchaseAmountFcfa:960000,updatedAt:12},auth('cfo'))).status,200,'CFO can stamp an actual lot price through the finance path');
  assert.equal((await put(pricedPath,{...pricedQc,purchasePricePerKgFcfa:480,purchaseAmountFcfa:960000,updatedAt:13},auth('qc'))).status,403,'QC cannot change a chief priced snapshot');
  assert.equal((await put(intakePath,{...graded,weightKg:2100},auth('qc'))).status,403,'QC weight denied');
  assert.equal((await put(intakePath,{...graded,supplierId:15},auth('qc'))).status,403,'QC supplier denied');
  assert.equal((await put(intakePath,{...graded,updatedAt:12},auth('qc'))).status,403,'second QC intake denied');
  const rejectedPath='farms/1/rcn_quality_batches/9102';
  const rejectOriginal={...original,id:9102,batchNumber:'QC-reject'};
  await put(rejectedPath,rejectOriginal,'owner');
  const rejectZero={...intakePayload,intakeGrade:'REJECT',qualityGrade:'REJECT'};
  assert.equal((await put(rejectedPath,{...rejectOriginal,...rejectZero},auth('qc'))).status,200,'REJECT can record no purchase at zero price and amount');
  const rejectPaidPath='farms/1/rcn_quality_batches/9103';
  const rejectPaidOriginal={...original,id:9103,batchNumber:'QC-reject-paid',purchasePricePerKgFcfa:350,purchaseAmountFcfa:700000};
  await put(rejectPaidPath,rejectPaidOriginal,'owner');
  const rejectPaid={...intakePayload,intakeGrade:'REJECT',qualityGrade:'REJECT',purchasePricePerKgFcfa:350,purchaseAmountFcfa:700000};
  assert.equal((await put(rejectPaidPath,{...rejectPaidOriginal,...rejectPaid},auth('qc'))).status,200,'REJECT QC preserves a chief typed Path B snapshot');
  const invalidIntake=async(id,overrides,label,seed={})=>{
    const path='farms/1/rcn_quality_batches/'+id;
    const row={...original,id,batchNumber:'QC-negative-'+id,...seed};
    await put(path,row,'owner');
    assert.equal((await put(path,{...row,...intakePayload,...overrides},auth('qc'))).status,403,label);
  };
  await invalidIntake(9110,{purchaseAmountFcfa:1000002},'QC cannot invent an amount');
  await invalidIntake(9111,{purchasePricePerKgFcfa:-1},'negative purchase price denied');
  await invalidIntake(9112,{purchasePricePerKgFcfa:500.5},'non-integer purchase price denied');
  await invalidIntake(9113,{purchaseAmountFcfa:-1},'negative purchase amount denied');
  await invalidIntake(9114,{purchaseAmountFcfa:1000000.5},'non-integer purchase amount denied');
  await invalidIntake(9115,{intakeGrade:'REJECT',qualityGrade:'REJECT',purchasePricePerKgFcfa:0,purchaseAmountFcfa:100},'zero price requires zero amount');
  await invalidIntake(9116,{intakeGrade:'REJECT',qualityGrade:'REJECT',purchasePricePerKgFcfa:0,purchaseAmountFcfa:0},'QC cannot clear an existing typed price',
    {purchasePricePerKgFcfa:350,purchaseAmountFcfa:700000});
  const crossFarmOriginal={...original,id:9120,farmId:2,batchNumber:'QC-cross-farm'};
  await put('farms/2/rcn_quality_batches/9120',crossFarmOriginal,'owner');
  assert.equal((await put('farms/2/rcn_quality_batches/9120',{...crossFarmOriginal,...intakePayload},auth('qc'))).status,403,'cross-farm QC intake denied');
  assert.equal((await put(rejectedPath,{...rejectZero,purchasePricePerKgFcfa:500,purchaseAmountFcfa:1000000},auth('qc'))).status,403,'QC cannot set a price on REJECT');
  assert.equal((await put(intakePath,{...graded,qualityGrade:'STANDARD'},auth('field'))).status,403,'FO update denied');
  const crossChiefPath='farms/2/rcn_quality_batches/9121';
  const crossChiefLot={...pricedOriginal,farmId:2};
  await put(crossChiefPath,crossChiefLot,'owner');
  assert.equal((await put(crossChiefPath,{...crossChiefLot,purchasePricePerKgFcfa:480,purchaseAmountFcfa:960000,updatedAt:13},auth('cfo'))).status,403,'CFO cannot price a cross-farm lot');
  // Exact allowed field shape emitted by createQcTrace after its intentional private-field normalization.
  const trace={id:9101,farmId:1,qualityBatchId:9100,supplierId:14,supplierName:'Madinani',batchNumber:'QC-test',
    qualityGrade:'Premium',rawWeightKg:2000,weightKg:2000,kernelWeightKg:0,yieldPercentage:0,pricePerKg:0,totalAmount:0,
    revenueId:null,buyer:null,destination:null,harvestYear:2026,certificationIds:[],verificationCode:'',
    sustainabilityMetrics:{},processingLocation:'',processingMethod:'',processingFacility:'',shellingMethod:'',gradingMethod:'',
    processingDate:0,exportDate:0,grade:'PREMIUM',documents:[],traceabilityUrl:'',masterBatchId:'',createdAt:1,updatedAt:1,isSynced:true};
  assert.equal((await put('farms/1/batch_traceability/9101',trace,auth('qc'))).status,200,'QC linked trace');
  assert.equal((await put('farms/1/batch_traceability/9101',{...trace,rawWeightKg:3000},auth('qc'))).status,403,'QC trace update denied');
  assert.equal((await put('farms/2/batch_traceability/9102',{...trace,id:9102,farmId:2},auth('qc'))).status,403,'cross farm trace denied');
  const noIdentityPath='farms/1/batch_traceability/9117';
  const noIdentity={...trace,id:9117,batchNumber:'QC-9117',verificationCode:null,digitalSignature:null,verificationUrl:null,signedAt:0};
  assert.equal((await put(noIdentityPath,noIdentity,auth('owner'))).status,200,'owner creates legacy null-identity trace');
  assert.equal((await put(noIdentityPath,{...noIdentity,rawWeightKg:4900,updatedAt:2},auth('owner'))).status,200,'null-code ordinary trace edit allowed');
  assert.equal((await put(noIdentityPath,{...noIdentity,verificationCode:'FIX111-PARTIAL',updatedAt:3},auth('owner'))).status,403,'partial code-only identity denied');
  assert.equal((await put(noIdentityPath,{...noIdentity,digitalSignature:'signature-without-code',updatedAt:3},auth('owner'))).status,403,'partial signature-only identity denied');
  const fullIdentity={...noIdentity,verificationCode:'FIX111-CANONICAL',digitalSignature:'signature-9117',
    verificationUrl:'https://example.test/trace/9117',signedAt:1700000000000,updatedAt:3};
  assert.equal((await put(noIdentityPath,fullIdentity,auth('owner'))).status,200,'complete one-time verification backfill allowed');
  assert.equal((await put(noIdentityPath,{...fullIdentity,verificationCode:'FIX111-ROTATED',updatedAt:4},auth('owner'))).status,403,'verification code change denied');
  assert.equal((await put(noIdentityPath,{...fullIdentity,digitalSignature:'changed-signature',updatedAt:4},auth('owner'))).status,403,'completed signature change denied');
  assert.equal((await put(noIdentityPath,{...fullIdentity,verificationUrl:'https://example.test/changed',updatedAt:4},auth('owner'))).status,403,'completed verification URL change denied');
  assert.equal((await put(noIdentityPath,{...fullIdentity,signedAt:1700000000001,updatedAt:4},auth('owner'))).status,403,'completed signed timestamp change denied');
  const codeOnlyPath='farms/1/batch_traceability/9118';
  const codeOnly={...trace,id:9118,batchNumber:'QC-9118',verificationCode:'FIX111-OLD-CODE'};
  assert.equal((await put(codeOnlyPath,codeOnly,auth('owner'))).status,200,'legacy code-only server trace created');
  assert.equal((await put(codeOnlyPath,{...codeOnly,digitalSignature:'signature-9118',
    verificationUrl:'https://example.test/trace/9118',signedAt:1700000000018,updatedAt:2},auth('owner'))).status,200,'missing signature completion with unchanged code allowed');
  assert.equal((await put(codeOnlyPath,{...codeOnly,digitalSignature:'changed-signature',
    verificationUrl:'https://example.test/trace/9118',signedAt:1700000000018,updatedAt:3},auth('owner'))).status,403,'signature change after completion denied');
  const packedPath='farms/1/rcn_quality_batches/9150';
  const packed={id:9150,farmId:1,productType:'RCN',weightKg:2000,batchNumber:'LOT-9150',kernelQcDate:0};
  await put(packedPath,packed,'owner');
  // Keep in parity with FirebaseManager.updateRcnKernelQc's exact field list.
  const kernelQc={...packed,kernelMoistureContent:5.5,kernelNutCountPerKg:180,kernelDefectiveRate:1.2,
    brokenKernels:2,aflatoxinPpb:3,aflatoxinB1Ppb:1,heavyMetalsPpb:0.2,pesticideResiduePpb:0.1,
    kernelQualityScore:95,testResults:{sample:'KQC-9150'},kernelQcDate:123,kernelQcBy:'QC',kernelQcVerdict:'PASS',updatedAt:124};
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

  const d91Roles={
    d91owner:{role:'OWNER'}, d91ceo:{role:'CEO'}, d91cfo:{role:'MANAGER',businessRoles:['CFO']},
    d91cd:{role:'MANAGER',businessRoles:['COMMERCIAL_DIRECTOR']}, d91manager:{role:'MANAGER'},
    d91ndc:{role:'MANAGER',businessRoles:['NDC_MANAGER']}, d91compliance:{role:'COMPLIANCE_OFFICER'},
    d91supervisor:{role:'SUPERVISOR',businessRoles:['NDC_SUPERVISOR']},
    d94field:{role:'SUPERVISOR',businessRoles:['FIELD_SUPERVISOR']},
    d94unset:{role:'SUPERVISOR'},
    d94conflict:{role:'SUPERVISOR',businessRoles:['FIELD_SUPERVISOR','NDC_SUPERVISOR']},
    d91field:{role:'FIELD_OFFICER'}, d91qc:{role:'QC_OFFICER'},
    d91operator:{role:'OPERATOR'}, d91forklift:{role:'FORKLIFT_OPERATOR'},
  };
  for(const [uid,user] of Object.entries(d91Roles))
    await put('users/'+uid,{...user,farmId:'1',isActive:true},'owner');

  // Fix 95 Certs matrix: QC reads; Manager reads only; Owner/CEO/Compliance create and update;
  // delete remains Owner/CEO only. Exercise both primary collections for every role.
  const d95Readers=new Set(['d91owner','d91ceo','d91compliance','d91manager','d91qc']);
  const d95Editors=new Set(['d91owner','d91ceo','d91compliance']);
  const d95Deleters=new Set(['d91owner','d91ceo']);
  for(const collection of ['certifications','documents']){
    for(const uid of ['d91owner','d91ceo','d91compliance','d91manager','d91qc','d91supervisor','d91field']){
      const token=auth(uid), seed=`farms/1/${collection}/d95-seed-${uid}`;
      const create=`farms/1/${collection}/d95-create-${uid}`;
      await put(seed,{id:`d95-seed-${uid}`,farmId:1,status:'NOT_STARTED'},'owner');
      assert.equal((await get(seed,token)).status,d95Readers.has(uid)?200:403,`${uid} Certs ${collection} read matrix`);
      assert.equal((await put(create,{id:`d95-create-${uid}`,farmId:1,status:'NOT_STARTED'},token)).status,
        d95Editors.has(uid)?200:403,`${uid} Certs ${collection} create matrix`);
      assert.equal((await put(seed,{id:`d95-seed-${uid}`,farmId:1,status:'CERTIFIED'},token)).status,
        d95Editors.has(uid)?200:403,`${uid} Certs ${collection} update/status matrix`);
      assert.equal((await remove(seed,token)).status,d95Deleters.has(uid)?200:403,`${uid} Certs ${collection} delete matrix`);
    }
  }
  const evidencePath='farms/1/photos/d95-inspection-evidence';
  const evidence={farmId:1,inspectionId:'d95-inspection',photoType:'INSPECTION',downloadUrl:'https://example.test/evidence.jpg'};
  await put(evidencePath,evidence,'owner');
  assert.equal((await get(evidencePath,auth('d91qc'))).status,200,'QC reads Certs evidence metadata');
  assert.equal((await get(evidencePath,auth('d91manager'))).status,200,'Manager reads Certs evidence metadata');
  assert.equal((await put(evidencePath,{...evidence,downloadUrl:'https://example.test/manager.jpg'},auth('d91manager'))).status,403,
    'Manager cannot replace Certs evidence metadata');
  assert.equal((await put('farms/1/photos/d95-manager-evidence',evidence,auth('d91manager'))).status,403,
    'Manager cannot create Certs evidence metadata');
  assert.equal((await remove(evidencePath,auth('d91compliance'))).status,403,'Compliance cannot delete Certs evidence metadata');
  assert.equal((await remove(evidencePath,auth('d91ceo'))).status,200,'CEO may delete Certs evidence metadata');

  const chiefUids=['d91owner','d91ceo','d91cfo'];
  const nonChiefUids=['d91cd','d91manager','d91ndc','d91compliance','d91supervisor','d91field','d91qc','d91operator','d91forklift'];
  const f2Account={id:'f2-account-411',kind:'ACCOUNT',code:'411',name:'Buyers who owe us',label:'Clients',className:'4 · Who owes whom',type:'4',active:true};
  assert.equal((await put('farms/1/accounts/f2-account-411',f2Account,auth('d91cfo'))).status,200,'CFO may create chart account');
  assert.equal((await get('farms/1/accounts/f2-account-411',auth('d91owner'))).status,200,'Owner reads chart account');
  assert.equal((await get('farms/1/accounts/f2-account-411',auth('d91cd'))).status,403,'Commercial Director cannot read chart');
  assert.equal((await get('farms/1/accounts/f2-account-411',auth('d91supervisor'))).status,403,'Supervisor cannot read chart');
  assert.equal((await put('farms/1/accounts/f2-account-411',{...f2Account,active:false},auth('d91cfo'))).status,200,'CFO may deactivate account');
  assert.equal((await put('farms/1/accounts/f2-account-411',{...f2Account,name:'changed'},auth('d91cfo'))).status,403,'chart account labels cannot be overwritten');
  const f2Journal={id:'f2-journal-balanced',kind:'JOURNAL',journal:'OD',number:'OD-2026-001',total:40000,debitTotal:40000,creditTotal:40000,lines:[{code:'661',debit:40000,credit:0},{code:'521',debit:0,credit:40000}]};
  assert.equal((await put('farms/1/journal_entries/f2-journal-balanced',f2Journal,auth('d91cfo'))).status,200,'balanced journal accepted for CFO');
  assert.equal((await get('farms/1/journal_entries/f2-journal-balanced',auth('d91ceo'))).status,200,'CEO reads journal entry');
  assert.equal((await get('farms/1/journal_entries/f2-journal-balanced',auth('d91cd'))).status,403,'Commercial Director cannot read journal');
  assert.equal((await put('farms/1/journal_entries/f2-journal-unbalanced',{...f2Journal,id:'f2-journal-unbalanced',creditTotal:39999},auth('d91cfo'))).status,403,'unbalanced journal rejected in rules');
  assert.equal((await put('farms/1/journal_entries/f2-journal-nonchief',{...f2Journal,id:'f2-journal-nonchief'},auth('d91supervisor'))).status,403,'Supervisor cannot create journal entry');
  assert.equal((await remove('farms/1/journal_entries/f2-journal-balanced',auth('d91owner'))).status,403,'posted journal cannot be deleted');
  const f2Counter={id:'journal-OD-2026',journal:'OD',fiscalYear:2026,sequence:1,updatedAt:1};
  assert.equal((await put('farms/1/finance_counters/journal-OD-2026',f2Counter,auth('d91supervisor'))).status,403,'non-chief cannot allocate journal numbers');
  assert.equal((await put('farms/1/finance_counters/journal-OD-2026',f2Counter,auth('d91cfo'))).status,200,'chief may initialize journal sequence');
  assert.equal((await put('farms/1/finance_counters/journal-OD-2026',{...f2Counter,sequence:2,updatedAt:2},auth('d91cfo'))).status,200,'journal sequence may increment by one');
  assert.equal((await put('farms/1/finance_counters/journal-OD-2026',{...f2Counter,sequence:1,updatedAt:3},auth('d91cfo'))).status,403,'journal sequence cannot reset or decrement');
  const cfoSale={status:'ACCEPTED',buyerId:'buyer-1',createdBy:'d91cfo',batchIds:['LOT-D91']};
  const cdSale={status:'ACCEPTED',buyerId:'buyer-2',createdBy:'d91cd',batchIds:['LOT-D91-CD']};
  await put('farms/1/sale_offers/d91-cfo-sale',cfoSale,'owner');
  await put('farms/1/sale_offers/d91-cd-sale',cdSale,'owner');
  await put('farms/1/buyers/d91-buyer',{companyName:'Private buyer'},'owner');
  await put('farms/1/finance_counters/invoice',{next:10},'owner');

  assert.equal((await put('farms/1/warehouse_parts/d91-supervisor-part',
    {id:'d91-supervisor-part',farmId:1,batchId:9100,code:'DISPATCH-D91',kg:20},auth('d91supervisor'))).status,200,
    'NDC Supervisor warehouse confirmation remains allowed');
  const d94Task={id:'d94-field-task',farmId:1,workArea:'FIELD',type:'HARVEST',createdByUid:'d94field',title:'Field work'};
  assert.equal((await put('farms/1/tasks/d94-field-task',d94Task,auth('d94field'))).status,200,'Field Supervisor creates own-area task');
  assert.equal((await get('farms/1/tasks/d94-field-task',auth('d94field'))).status,200,'Field Supervisor reads own-area task');
  assert.equal((await get('farms/1/tasks/d94-field-task',auth('d91supervisor'))).status,403,'NDC Supervisor cannot read Field task');
  assert.equal((await put('farms/1/tasks/d94-wrong-area',{...d94Task,id:'d94-wrong-area',workArea:'NDC'},auth('d94field'))).status,403,'Field Supervisor cannot create NDC task');
  assert.equal((await put('farms/1/tasks/d94-unset-task',{...d94Task,id:'d94-unset-task'},auth('d94unset'))).status,403,'unassigned Supervisor cannot create task');
  assert.equal((await put('farms/1/tasks/d94-conflict-task',{...d94Task,id:'d94-conflict-task'},auth('d94conflict'))).status,403,'conflicted Supervisor cannot create task');
  assert.equal((await get('farms/1/tasks/d94-field-task',auth('d94unset'))).status,403,'unassigned Supervisor cannot read legacy or scoped task');
  assert.equal((await put('farms/1/tasks/d96-field-loading',{...d94Task,id:'d96-field-loading',type:'LOADING'},auth('d94field'))).status,403,'Field Supervisor cannot create NDC-only task type');
  const d96NdcTask={id:'d96-ndc-loading',farmId:1,workArea:'NDC',type:'LOADING',createdByUid:'d91supervisor',title:'NDC loading'};
  assert.equal((await put('farms/1/tasks/d96-ndc-loading',d96NdcTask,auth('d91supervisor'))).status,200,'NDC Supervisor creates NDC task type');
  const d99ContractorTask={id:'d99-ndc-contractor',farmId:1,workArea:'NDC',type:'CONTRACTOR_WORK',createdByUid:'d91supervisor',title:'Contractor Work'};
  assert.equal((await put('farms/1/tasks/d99-ndc-contractor',d99ContractorTask,auth('d91supervisor'))).status,200,'NDC Supervisor creates contractor task with numeric app farmId');
  assert.equal((await put('farms/1/tasks/d99-string-farm', {...d99ContractorTask,id:'d99-string-farm',farmId:'1'},auth('d91supervisor'))).status,403,'NDC task rejects string farmId');
  const {workArea: ignoredArea, ...d99MissingAreaTask}=d99ContractorTask;
  assert.equal((await put('farms/1/tasks/d99-missing-area',{...d99MissingAreaTask,id:'d99-missing-area'},auth('d91supervisor'))).status,403,'NDC task rejects missing workArea');
  assert.equal((await put('farms/1/tasks/d99-ndc-contractor',{...d99ContractorTask,status:'COMPLETED',completedDate:13,updatedAt:13},auth('d91supervisor'))).status,200,'NDC Supervisor update retains numeric farm, area, creator and task type contract');
  assert.equal((await get('farms/1/tasks/d99-ndc-contractor',auth('d94field'))).status,403,'Field Supervisor cannot read NDC contractor task');
  const d99ContractorAssignment={id:'d99-typed-contractor',farmId:1,taskId:'d99-ndc-contractor',assignedTo:'Typed contractor: Kader',assignedAt:12,workArea:'NDC'};
  assert.equal((await put('farms/1/task_assignments/d99-typed-contractor',d99ContractorAssignment,auth('d91supervisor'))).status,200,'NDC Supervisor assigns a typed contractor using numeric farmId');
  assert.equal((await get('farms/1/task_assignments/d99-typed-contractor',auth('d94field'))).status,403,'Field Supervisor cannot read NDC typed-contractor assignment');
  assert.equal((await put('farms/1/tasks/d96-ndc-harvest',{...d96NdcTask,id:'d96-ndc-harvest',type:'HARVEST'},auth('d91supervisor'))).status,403,'NDC Supervisor cannot create Field-only task type');
  assert.equal((await put('farms/1/tasks/d96-internal-mismatch',{...d94Task,id:'d96-internal-mismatch',createdByUid:'d91owner',type:'LOADING'},auth('d91owner'))).status,403,'internal role cannot write mismatched area/type pair');
  for(const [area,type] of [['FIELD','MAINTENANCE'],['FIELD','OTHER'],['NDC','MAINTENANCE'],['NDC','OTHER']]){
    assert.equal((await put(`farms/1/tasks/d96-shared-${area}-${type}`,{id:`d96-shared-${area}-${type}`,farmId:1,workArea:area,type,createdByUid:'d91owner',title:'Shared type'},auth('d91owner'))).status,200,`${type} is shared with ${area}`);
  }
  const d96FieldAssignment={id:'d96-field-assignment',farmId:1,taskId:'d94-field-task',assignedTo:'Worker One',assignedAt:10,workArea:'FIELD'};
  assert.equal((await put('farms/1/task_assignments/d96-field-assignment',d96FieldAssignment,auth('d91owner'))).status,200,'assignment area matching parent is accepted');
  assert.equal((await put('farms/1/task_assignments/d96-forged-assignment',{...d96FieldAssignment,id:'d96-forged-assignment',workArea:'NDC'},auth('d91owner'))).status,403,'forged assignment area differing from parent is denied');
  const d96NdcAssignment={id:'d96-ndc-assignment',farmId:1,taskId:'d96-ndc-loading',assignedTo:'Worker Two',assignedAt:11,workArea:'NDC'};
  assert.equal((await put('farms/1/task_assignments/d96-ndc-assignment',d96NdcAssignment,auth('d91owner'))).status,200,'NDC assignment area matching parent is accepted');
  assert.equal((await listWhere('task_assignments','workArea','FIELD',auth('d94field'))).status,200,'Field Supervisor may run own-area assignment query');
  assert.equal((await listWhere('task_assignments','workArea','NDC',auth('d94field'))).status,403,'Field Supervisor cannot run NDC assignment query');
  assert.equal((await listWhere('task_assignments','workArea','NDC',auth('d91supervisor'))).status,200,'NDC Supervisor may run own-area assignment query');
  assert.equal((await get('farms/1/task_assignments/d96-field-assignment',auth('d91supervisor'))).status,403,'NDC Supervisor cannot get a Field assignment');
  assert.equal((await listWhere('task_assignments','workArea','FIELD',auth('d94unset'))).status,403,'unassigned Supervisor cannot query assignments');
  assert.equal((await get('farms/1/task_assignments/d96-field-assignment',auth('d94unset'))).status,403,'unassigned Supervisor cannot get assignments');
  assert.equal((await put('farms/1/warehouse_parts/d94-field-part',
    {id:'d94-field-part',farmId:1,batchId:9100,code:'DISPATCH-D94-FIELD',kg:20},auth('d94field'))).status,403,'Field Supervisor cannot confirm warehouse work');
  assert.equal((await put('farms/1/warehouse_parts/d94-unset-part',
    {id:'d94-unset-part',farmId:1,batchId:9100,code:'DISPATCH-D94-UNSET',kg:20},auth('d94unset'))).status,403,'unassigned Supervisor cannot confirm warehouse work');
  await put('farms/1/blocks/d94-block',{name:'Field block'},'owner');
  assert.equal((await get('farms/1/blocks/d94-block',auth('d94field'))).status,200,'Field Supervisor reads block');
  assert.equal((await get('farms/1/blocks/d94-block',auth('d91supervisor'))).status,403,'NDC Supervisor cannot read block');

  // Legacy finance rows: every chief can read/create/update/delete; every other role is denied all operations.
  for(const collection of ['revenues','expenses']){
    for(const uid of chiefUids){
      const token=auth(uid), path=`farms/1/${collection}/d91-${uid}`;
      assert.equal((await put(path,{id:`d91-${uid}`,amount:20,totalAmount:20},token)).status,200,`${uid} creates ${collection}`);
      assert.equal((await get(path,token)).status,200,`${uid} reads ${collection}`);
      assert.equal((await get(`farms/1/${collection}`,token)).status,200,`${uid} lists ${collection}`);
      assert.equal((await put(path,{id:`d91-${uid}`,amount:21,totalAmount:21},token)).status,200,`${uid} updates ${collection}`);
      assert.equal((await remove(path,token)).status,200,`${uid} deletes ${collection}`);
    }
    const protectedPath=`farms/1/${collection}/d91-protected`;
    await put(protectedPath,{id:'d91-protected',amount:10,totalAmount:10},'owner');
    for(const uid of nonChiefUids){
      const token=auth(uid), createPath=`farms/1/${collection}/d91-create-${uid}`;
      assert.equal((await get(protectedPath,token)).status,403,`${uid} cannot get ${collection}`);
      assert.equal((await get(`farms/1/${collection}`,token)).status,403,`${uid} cannot list ${collection}`);
      assert.equal((await put(createPath,{id:`d91-create-${uid}`,amount:1,totalAmount:1},token)).status,403,`${uid} cannot create ${collection}`);
      assert.equal((await put(protectedPath,{id:'d91-protected',amount:11,totalAmount:11},token)).status,403,`${uid} cannot update ${collection}`);
      assert.equal((await remove(protectedPath,token)).status,403,`${uid} cannot delete ${collection}`);
    }
  }

  // These collections intentionally have no direct client access, including for finance chiefs.
  for(const collection of ['sale_offers','buyers','finance_counters']){
    const protectedPath=`farms/1/${collection}/d91-protected`;
    await put(protectedPath,{id:'d91-protected',status:'ACCEPTED',buyerId:'buyer-1',createdBy:'d91cfo',next:1},'owner');
    for(const uid of Object.keys(d91Roles)){
      const token=auth(uid), createPath=`farms/1/${collection}/d91-create-${uid}`;
      assert.equal((await get(protectedPath,token)).status,403,`${uid} cannot get ${collection}`);
      assert.equal((await get(`farms/1/${collection}`,token)).status,403,`${uid} cannot list ${collection}`);
      assert.equal((await put(createPath,{id:`d91-create-${uid}`,status:'ACCEPTED'},token)).status,403,`${uid} cannot create ${collection}`);
      assert.equal((await put(protectedPath,{id:'d91-protected',status:'REJECTED'},token)).status,403,`${uid} cannot update ${collection}`);
      assert.equal((await remove(protectedPath,token)).status,403,`${uid} cannot delete ${collection}`);
    }
  }

  // Server-style get() from financeBase remains usable while sale_offers is client-denied.
  const receipt={id:'d91-receipt',actorUid:'d91cfo',saleId:'d91-cfo-sale',buyerId:'buyer-1',createdAt:1,
    kind:'RECEIPT',amountFcfa:100,bankReference:'D91-REF',valueDate:'2026-12-25'};
  assert.equal((await put('farms/1/payment_receipts/d91-receipt',receipt,auth('d91cfo'))).status,200,'CFO receipt create can evaluate denied sale offer');
  const d91Delivery={id:'d91-delivery',actorUid:'d91cd',saleId:'d91-cd-sale',buyerId:'buyer-2',createdAt:2,
    kind:'DELIVERY',evidenceType:'BUYER_CONFIRMATION',evidenceNote:'Buyer confirmed receipt',deliveryDate:'2026-12-25',dispatched:true};
  assert.equal((await put('farms/1/sale_deliveries/d91-delivery',d91Delivery,auth('d91cd'))).status,200,'CD own-sale delivery can evaluate denied sale offer');
  assert.equal((await put('farms/1/sale_deliveries/d91-delivery-other',{...d91Delivery,id:'d91-delivery-other',saleId:'d91-cfo-sale'},auth('d91cd'))).status,403,'CD cannot deliver another manager sale');
  const waiver={id:'d91-waiver-owner',actorUid:'d91owner',saleId:'d91-cfo-sale',buyerId:'buyer-1',createdAt:3,kind:'WAIVER',reason:'test'};
  assert.equal((await put('farms/1/gate_waivers/d91-waiver-owner',waiver,auth('d91owner'))).status,200,'Owner waiver allowed');
  assert.equal((await put('farms/1/gate_waivers/d91-waiver-ceo',{...waiver,id:'d91-waiver-ceo',actorUid:'d91ceo'},auth('d91ceo'))).status,200,'CEO waiver allowed');
  assert.equal((await put('farms/1/gate_waivers/d91-waiver-cfo',{...waiver,id:'d91-waiver-cfo',actorUid:'d91cfo'},auth('d91cfo'))).status,403,'CFO waiver denied');

  // Non-chief trace writers may preserve operational work but cannot add finance or buyer fields.
  const traceFinanceKeys={buyer:'Private buyer',destination:'Abidjan',pricePerKg:5,totalAmount:500,revenueId:'d91-revenue',receivedBy:'buyer-1',shipmentName:'Private shipment'};
  for(const collection of ['batch_traceability','master_traceability']){
    for(const uid of ['d91manager','d91compliance']){
      const token=auth(uid), safePath=`farms/1/${collection}/d91-safe-${uid}`;
      const safe={id:`d91-safe-${uid}`,farmId:1,status:'ACTIVE',buyer:null,destination:null,pricePerKg:0,totalAmount:0,revenueId:null};
      assert.equal((await put(safePath,safe,token)).status,200,`${uid} creates clean ${collection}`);
      assert.equal((await put(safePath,{...safe,status:'REVIEWED'},token)).status,200,`${uid} updates operational ${collection} field`);
      for(const [key,value] of Object.entries(traceFinanceKeys)){
        assert.equal((await put(safePath,{...safe,[key]:value},token)).status,403,`${uid} cannot update ${key} on ${collection}`);
        const createPath=`farms/1/${collection}/d91-priced-${uid}-${key}`;
        assert.equal((await put(createPath,{...safe,id:createPath.split('/').pop(),[key]:value},token)).status,403,`${uid} cannot create ${collection} with ${key}`);
      }
    }
    const chiefPath=`farms/1/${collection}/d91-chief-price`;
    await put(chiefPath,{id:'d91-chief-price',farmId:1,status:'ACTIVE',buyer:null,destination:null,pricePerKg:0,totalAmount:0,revenueId:null,receivedBy:null,shipmentName:null},'owner');
    assert.equal((await put(chiefPath,{id:'d91-chief-price',farmId:1,status:'ACTIVE',buyer:'Buyer',destination:'Port',pricePerKg:500,totalAmount:1000,revenueId:'d91-revenue'},auth('d91cfo'))).status,403,`CFO cannot put finance fields back on ${collection}`);
  }
  const traceFinanceDoc='farms/1/traceability_finance/batch-9101';
  assert.equal((await put(traceFinanceDoc,{id:'batch-9101',kind:'batch',farmId:1,traceId:'9101',buyer:'Buyer'},auth('d91cfo'))).status,200,'CFO writes trace finance sidecar');
  assert.equal((await get(traceFinanceDoc,auth('d91manager'))).status,403,'plain Manager cannot read trace finance');
  assert.equal((await get(traceFinanceDoc,auth('d91compliance'))).status,403,'Compliance cannot read trace finance');
  assert.equal((await get(traceFinanceDoc,auth('d91cfo'))).status,200,'CFO reads trace finance sidecar');
  assert.equal((await get('farms/1/batch_traceability/9101',auth('qc'))).status,200,'QC reads farm trace operational fields');
  assert.equal((await get('farms/1/suppliers/14',auth('qc'))).status,200,'QC reads supplier records');
  assert.equal((await list('batch_traceability',auth('qc'))).status,200,'QC may list farm trace operational fields');
  assert.equal((await list('suppliers',auth('qc'))).status,200,'QC may list farm suppliers');
  assert.equal((await list('master_traceability',auth('qc'))).status,403,'QC cannot list master traces');
  assert.equal((await list('traceability_finance',auth('d91manager'))).status,403,'Manager cannot list trace finance');
  assert.equal((await list('traceability_finance',auth('d91cfo'))).status,200,'CFO may list trace finance');
  await put('farms/1/blocks/d97-block',{id:'d97-block',farmId:1,name:'Test block'},'owner');
  assert.equal((await get('farms/1/blocks/d94-block',auth('field'))).status,200,'Field Officer reads blocks');
  assert.equal((await list('blocks',auth('field'))).status,200,'Field Officer may list farm blocks');
  assert.equal((await get('farms/1/blocks/d97-block',auth('otherfield'))).status,403,'Field Officer cannot read cross-farm blocks');

  // Supervisor DISPATCH_BLOCKED event is deliberately buyer- and amount-free; own get works, unfiltered list and receipt event do not.
  const blockedEvent={id:'d91-supervisor-blocked',saleId:'d91-cfo-sale',actorUid:'d91supervisor',actorName:'Supervisor',
    capacity:'SUPERVISOR',createdAt:4,kind:'DISPATCH_BLOCKED',isSimulation:false};
  assert.equal(Object.keys(blockedEvent).some(k=>/buyer|amount|price|outstanding|received|shortfall|upfront/i.test(k)),false,'blocked audit fixture has no buyer or money fields');
  assert.equal((await put('farms/1/finance_audit_events/d91-supervisor-blocked',blockedEvent,auth('d91supervisor'))).status,200,'Supervisor may create own amount-free blocked event');
  const receiptAudit={id:'d91-receipt-audit',saleId:'d91-cfo-sale',buyerId:'buyer-1',actorUid:'d91cfo',createdAt:5,
    kind:'RECEIPT_RECORDED',amountFcfa:100,bankReference:'D91-REF',valueDate:'2026-12-25'};
  await put('farms/1/finance_audit_events/d91-receipt-audit',receiptAudit,'owner');
  assert.equal((await get('farms/1/finance_audit_events/d91-supervisor-blocked',auth('d91supervisor'))).status,200,'Supervisor reads own blocked event');
  assert.equal((await get('farms/1/finance_audit_events/d91-receipt-audit',auth('d91supervisor'))).status,403,'Supervisor cannot read receipt event');
  assert.equal((await get('farms/1/finance_audit_events',auth('d91supervisor'))).status,403,'unfiltered audit list is denied to Supervisor');

  // Fix 132: chief template writes validate category scope, while holder advances remain holder-only.
  const recurringTemplate=(id,categoryKey,recorderCapacity,overrides={})=>({
    id,farmId:1,title:'Seed caretaker salary',categoryKey,payeeName:'SIAKA SANGARE',guideAmount:25000,guideNote:'',frequency:'Monthly',
    firstDueDate:'2027-01-31',nextDueDate:'2027-01-31',endDate:'2027-05-31',recorderCapacity,allocation:'None',
    evidenceRequired:true,contractAttachment:'',authorisationRef:'',status:'ACTIVE',history:[],lastDraftDueDate:'',
    createdAt:1,updatedAt:1,createdByUid:'d91ceo',updatedByUid:'d91ceo',...overrides});
  const recurringAudit=(id,templateId,capacity)=>({id,templateId,farmId:1,changedByUid:'d91ceo',changedAt:1,
    oldValue:'',newValue:'seeded salary',recorderCapacityBefore:'',recorderCapacityAfter:capacity});
  const recurringCreateBatch=async(id,categoryKey,capacity)=>commitBatch([
    [`farms/1/recurring_expenses/${id}`,recurringTemplate(id,categoryKey,capacity)],
    [`farms/1/recurring_template_audit/${id}-audit`,recurringAudit(`${id}-audit`,id,capacity)]
  ],auth('d91ceo'));
  assert.equal((await recurringCreateBatch('fix132-a-no-category','SALARIES','COMPLIANCE_HR')).status,200,
    'CEO batch creates Salaries / COMPLIANCE_HR from seeded scope without a category document');
  console.log('Fix 132 (a): chief + missing seeded Salaries category + template/audit batch → ALLOWED');
  assert.equal((await recurringCreateBatch('fix132-d-seeded-out-of-scope','SALARIES','FARM_DIRECTOR')).status,403,
    'CEO cannot create Salaries / Farm Director when only the seeded scope exists');
  console.log('Fix 132 (d): chief + seeded Salaries / Farm Director out of scope → REFUSED');
  assert.equal((await put('farms/1/expense_categories/SALARIES',{active:true,recorderScopes:['COMPLIANCE_HR']},auth('d91ceo'))).status,200,
    'chief may store the Salaries category scope');
  assert.equal((await recurringCreateBatch('fix132-b-stored-allowed','SALARIES','COMPLIANCE_HR')).status,200,
    'CEO creates Salaries / COMPLIANCE_HR when stored scope includes the role');
  console.log('Fix 132 (b): chief + stored Salaries scope includes Compliance / HR → ALLOWED');
  assert.equal((await put('farms/1/expense_categories/SALARIES',{active:true,recorderScopes:['FARM_DIRECTOR']},auth('d91ceo'))).status,200,
    'chief may narrow the Salaries category scope');
  assert.equal((await recurringCreateBatch('fix132-c-stored-denied','SALARIES','COMPLIANCE_HR')).status,403,
    'stored Salaries scope excluding Compliance refuses the template and audit batch');
  console.log('Fix 132 (c): chief + stored Salaries scope excludes Compliance / HR → REFUSED');
  assert.equal((await put('farms/1/expense_categories/SALARIES',{active:true,recorderScopes:['COMPLIANCE_HR']},auth('d91ceo'))).status,200,
    'restore stored Salaries scope for remaining checks');
  assert.equal((await recurringCreateBatch('fix132-d-seeded-fallback','EMPLOYER_SOCIAL_CHARGES','FARM_DIRECTOR')).status,403,
    'CEO cannot create a seeded out-of-scope category / Farm Director template');
  assert.equal((await recurringCreateBatch('fix132-e-rent-ceo','RENT','CEO')).status,200,
    'CEO may create a chiefs-only Rent template for CEO');
  assert.equal((await recurringCreateBatch('fix132-e-rent-compliance','RENT','COMPLIANCE_HR')).status,403,
    'CEO cannot create a chiefs-only Rent template for Compliance');
  console.log('Fix 132 (e): Rent / CEO → ALLOWED; Rent / Compliance / HR → REFUSED');
  const nonChiefTemplate=recurringTemplate('fix132-f-compliance-create','SALARIES','COMPLIANCE_HR',
    {createdByUid:'d91compliance',updatedByUid:'d91compliance'});
  assert.equal((await commitBatch([
    ['farms/1/recurring_expenses/fix132-f-compliance-create',nonChiefTemplate],
    ['farms/1/recurring_template_audit/fix132-f-compliance-create-audit',{
      ...recurringAudit('fix132-f-compliance-create-audit','fix132-f-compliance-create','COMPLIANCE_HR'),changedByUid:'d91compliance'}]
  ],auth('d91compliance'))).status,403,'Compliance / HR cannot create a recurring template or its audit');
  console.log('Fix 132 (f): scoped recorder cannot create a template or audit → REFUSED');
  const pausePath='farms/1/recurring_expenses/fix132-a-no-category';
  const paused={...recurringTemplate('fix132-a-no-category','SALARIES','COMPLIANCE_HR'),status:'PAUSED',updatedAt:2,history:['Paused']};
  assert.equal((await put(pausePath,paused,auth('d91ceo'))).status,200,'CEO can pause a seeded-scope scoped-role template');
  const ended={...paused,status:'ENDED',updatedAt:3,history:['Paused','Ended']};
  assert.equal((await put(pausePath,ended,auth('d91ceo'))).status,200,'CEO can end a seeded-scope scoped-role template');
  console.log('Fix 132 (g): chief can pause and end a scoped-role template → ALLOWED');
  const holderPath='farms/1/recurring_expenses/fix132-holder-advance';
  const holderTemplate=recurringTemplate('fix132-holder-advance','SALARIES','COMPLIANCE_HR');
  assert.equal((await put(holderPath,holderTemplate,auth('d91ceo'))).status,200,'CEO creates a holder-advance fixture');
  const advanced={...holderTemplate,lastDraftDueDate:'2027-01-31',updatedAt:4,history:['Draft created']};
  assert.equal((await put(holderPath,advanced,auth('d91compliance'))).status,200,'Compliance / HR holder may advance its template');
  const forgedAdvance={...advanced,lastDraftDueDate:'2027-02-28',updatedAt:5,history:['Draft created','Draft created']};
  assert.equal((await put(holderPath,forgedAdvance,auth('d91ndc'))).status,403,'Farm Director cannot advance a Compliance / HR template');
  console.log('Fix 132 (h): matching Compliance holder advance → ALLOWED; Farm Director advance → REFUSED');

  // Fix 135: only a never-submitted DRAFT can be softly discarded, with an append-only reason tombstone.
  const discardRecord=(id,overrides={})=>({id,farmId:1,reference:'',categoryKey:'SALARIES',accountCode:'607',supplierId:'',payeeName:'Seed caretaker',
    amountHt:24999,vatAmount:0,amountTtc:24999,currency:'XOF',originalAmount:0,exchangeRate:0,incurredDate:'2026-12-31',dueDate:'2027-01-31',
    description:'Seed caretaker example',attachmentRefs:[],noReceiptDeclared:false,allocationKind:'NONE',allocationLotRef:'',allocationBlockId:'',
    allocationProgramme:'',allocationSplits:[],state:'DRAFT',recorderUid:'d91compliance',recorderCapacity:'COMPLIANCE_HR',submittedAt:0,approvals:[],
    journalEntryId:'',simulation:false,payOnApproval:false,paymentMethod:'BANK',paymentReference:'',paymentValueDate:'',capitalTreatment:'EXPENSE',
    autoApprovalRuleVersion:'',history:[],recurringTemplateId:'SALARIES',...overrides});
  const discardEvent=(uid,reason='Leftover example draft')=>({id:'discard-event-'+uid,type:'DISCARDED',uid,capacity:uid==='d91compliance'?'COMPLIANCE_HR':'CEO',
    at:2,text:'Draft discarded',reason,changes:{}});
  const seedDiscard=(id,overrides={})=>put('farms/1/expense_records/'+id,discardRecord(id,overrides),'owner');
  const discard=(id,uid,overrides={})=>patchFields('farms/1/expense_records/'+id,{state:'DISCARDED',updatedAt:2,history:[discardEvent(uid)],...overrides},auth(uid));
  const ordinaryExpense=(id,overrides={})=>({ ...discardRecord(id,{recurringTemplateId:''}),recorderUid:'d91compliance',recorderCapacity:'COMPLIANCE_HR',...overrides });
  assert.equal((await put('farms/1/expense_records/fix135-ordinary-create',ordinaryExpense('fix135-ordinary-create'),auth('d91compliance'))).status,200,'ordinary scoped expense may be created without a template link');
  assert.equal((await put('farms/1/expense_records/fix135-bogus-create',ordinaryExpense('fix135-bogus-create',{recurringTemplateId:'SALARIES'}),auth('d91compliance'))).status,403,'new expense cannot use a category key as a template link');
  await seedDiscard('fix135-own-bogus-link');
  const ownDiscard=await discard('fix135-own-bogus-link','d91compliance');
  assert.equal(ownDiscard.status,200,'recorder may discard own never-submitted draft with bogus recurring link');
  await seedDiscard('fix135-empty-link',{recurringTemplateId:''});
  assert.equal((await discard('fix135-empty-link','d91compliance')).status,200,'recorder may discard own never-submitted draft with empty template link');
  await seedDiscard('fix135-chief-other',{recorderUid:'d91ndc',recorderCapacity:'NDC_MANAGER'});
  assert.equal((await discard('fix135-chief-other','d91ceo')).status,200,'chief may discard another recorder never-submitted draft');
  await seedDiscard('fix135-non-recorder');
  assert.equal((await discard('fix135-non-recorder','d91ndc')).status,403,'scoped non-recorder cannot discard another draft');
  await seedDiscard('fix135-has-approval',{approvals:[{uid:'d91ceo',action:'APPROVED'}]});
  assert.equal((await discard('fix135-has-approval','d91ceo')).status,403,'a draft with an approval cannot be discarded');
  await seedDiscard('fix135-has-journal',{journalEntryId:'posted-journal'});
  assert.equal((await discard('fix135-has-journal','d91ceo')).status,403,'a draft with a journal cannot be discarded');
  for(const [id,state,submittedAt] of [['fix135-submitted','SUBMITTED',1],['fix135-returned','RETURNED',1],['fix135-approved','APPROVED',1]]){
    await seedDiscard(id,{state,submittedAt,approvals:state==='SUBMITTED'?[{uid:'d91ceo',action:'SUBMITTED'}]:[]});
    assert.equal((await discard(id,'d91ceo')).status,403,state+' cannot be discarded');
  }
  await seedDiscard('fix135-amount-edit');
  assert.equal((await discard('fix135-amount-edit','d91compliance',{amountTtc:25000})).status,403,'discard cannot edit amount');
  await seedDiscard('fix135-history-shrink',{history:[{id:'recorded',type:'RECORDED',uid:'d91compliance',at:1,text:'Recorded'}]});
  assert.equal((await patchFields('farms/1/expense_records/fix135-history-shrink',{state:'DISCARDED',updatedAt:2,history:[]},auth('d91compliance'))).status,403,'history cannot shrink on discard');
  assert.equal((await patchFields('farms/1/expense_records/fix135-own-bogus-link',{state:'DRAFT',updatedAt:3,history:[discardEvent('d91compliance')]},auth('d91compliance'))).status,403,'DISCARDED is terminal');
  assert.equal((await remove('farms/1/expense_records/fix135-own-bogus-link',auth('d91ceo'))).status,403,'discard never enables hard delete');
  console.log('Fix 135: recorder/chief discard allowed with bogus/empty link; non-recorder, submitted/returned/approved, approvals, journal, amount edits, history shrink, terminal update, and hard delete refused');

  console.log(`Firestore rules passed: ${assertionCount} assertions (Certs role matrix, evidence metadata, Supervisor area matrix, scoped tasks, supplier/warehouse gates, finance roles, trace fields, Fix 132 recurring template scope, and Fix 135 discard matrix)`);
}
main().catch(e=>{console.error(e);process.exitCode=1;});

const test=require('node:test');
const assert=require('node:assert/strict');
const {initializeApp,getApps}=require('firebase-admin/app');
const {getFirestore}=require('firebase-admin/firestore');
const {getStorage}=require('firebase-admin/storage');
const {autoApproveExpense}=require('./expense-auto-approval');

const enabled=!!process.env.FIRESTORE_EMULATOR_HOST&&!!process.env.FIREBASE_STORAGE_EMULATOR_HOST&&!!process.env.FIREBASE_AUTH_EMULATOR_HOST;
test('Firestore and Storage emulator: fresh receipt auto-approves once; old and ineligible rows stay submitted',{skip:!enabled},async()=>{
  const app=getApps()[0]||initializeApp({projectId:'demo-farmos',storageBucket:'demo-farmos.appspot.com'});
  const db=getFirestore(app),bucket=getStorage(app).bucket('demo-farmos.appspot.com');
  const farmId=121000+Math.floor(Math.random()*10000),farm=db.collection('farms').doc(String(farmId));
  const expenseId='fix121-'+Date.now(),oldId=expenseId+'-old',otherId=expenseId+'-other',replacementId=expenseId+'-replacement';
  const path=`farms/${farmId}/expense_attachments/${expenseId}/receipt.pdf`;
  const oldPath=`farms/${farmId}/expense_attachments/${oldId}/receipt.pdf`;
  const fresh={id:expenseId,farmId,reference:'',categoryKey:'FUEL_LUBRICANTS',accountCode:'605',supplierId:'supplier-1',payeeName:'Seed supplier',amountHt:25000,vatAmount:0,amountTtc:25000,incurredDate:'2026-12-30',dueDate:'2027-01-02',attachmentRefs:[{path}],noReceiptDeclared:false,state:'SUBMITTED',recorderUid:'recorder-1',simulation:false,autoApprovalRuleVersion:'E2',approvals:[],submittedAt:Date.now(),updatedAt:Date.now(),payOnApproval:true,paymentMethod:'BANK',paymentReference:'TEST-REF',paymentValueDate:'2026-12-30'};
  const old={...fresh,id:oldId,attachmentRefs:[{path:oldPath}],autoApprovalRuleVersion:''};
  const other={...fresh,id:otherId,categoryKey:'OTHER',payOnApproval:false,attachmentRefs:[{path:`farms/${farmId}/expense_attachments/${otherId}/receipt.pdf`}]};
  const replacementPath=`farms/${farmId}/expense_attachments/${replacementId}/new.pdf`;
  const replacement={...fresh,id:replacementId,attachmentRefs:[{path:`farms/${farmId}/expense_attachments/${replacementId}/lost.pdf`,supersededAt:Date.now()},{path:replacementPath}]};
  try{
    await bucket.file(path).save(Buffer.from('fresh receipt'),{metadata:{contentType:'application/pdf'}});
    await bucket.file(oldPath).save(Buffer.from('old receipt'),{metadata:{contentType:'application/pdf'}});
    await bucket.file(replacementPath).save(Buffer.from('replacement receipt'),{metadata:{contentType:'application/pdf'}});
    await farm.collection('expense_records').doc(expenseId).set(fresh);
    await farm.collection('expense_records').doc(oldId).set(old);
    await farm.collection('expense_records').doc(otherId).set(other);
    await farm.collection('expense_records').doc(replacementId).set(replacement);
    assert.equal(await autoApproveExpense({db,bucket,farmId,expenseId}),true);
    assert.equal(await autoApproveExpense({db,bucket,farmId,expenseId}),false,'retry/double fire is idempotent');
    assert.equal(await autoApproveExpense({db,bucket,farmId,expenseId:oldId}),false,'pre-fix records are not swept');
    assert.equal(await autoApproveExpense({db,bucket,farmId,expenseId:otherId}),false,'Other never auto-approves');
    assert.equal(await autoApproveExpense({db,bucket,farmId,expenseId:replacementId}),true,'a verified replacement is enough even when the superseded local file is gone');
    const approved=(await farm.collection('expense_records').doc(expenseId).get()).data();
    assert.equal(approved.state,'APPROVED');assert.equal(approved.autoApproved,true);assert.match(approved.reference,/^EXP-\d{4}-\d{4}$/);
    assert.equal(approved.approvals.filter(a=>a.action==='AUTO_APPROVED').length,1);
    const journals=await farm.collection('journal_entries').where('sourceId','==',`EXPENSE:${expenseId}`).get();assert.equal(journals.size,1);
    const payments=await farm.collection('expense_payments').where('expenseId','==',expenseId).get();assert.equal(payments.size,1);
    const oldAfter=(await farm.collection('expense_records').doc(oldId).get()).data();assert.equal(oldAfter.state,'SUBMITTED');
    const otherAfter=(await farm.collection('expense_records').doc(otherId).get()).data();assert.equal(otherAfter.state,'SUBMITTED');
    const replacementAfter=(await farm.collection('expense_records').doc(replacementId).get()).data();assert.equal(replacementAfter.state,'APPROVED');assert.ok(replacementAfter.history.some(x=>x.type==='RECEIPT_UPLOADED'));assert.ok(replacementAfter.history.some(x=>x.type==='AUTO_APPROVED'));
  }finally{
    const docs=await farm.collection('expense_records').get();await Promise.all(docs.docs.map(d=>d.ref.delete()));
    const journals=await farm.collection('journal_entries').get();await Promise.all(journals.docs.map(d=>d.ref.delete()));
    const payments=await farm.collection('expense_payments').get();await Promise.all(payments.docs.map(d=>d.ref.delete()));
    await bucket.file(path).delete({ignoreNotFound:true});await bucket.file(oldPath).delete({ignoreNotFound:true});
    await bucket.file(`farms/${farmId}/expense_attachments/${otherId}/receipt.pdf`).delete({ignoreNotFound:true});
    await bucket.file(replacementPath).delete({ignoreNotFound:true});
    await farm.collection('expense_sequences').doc(String(new Date().getUTCFullYear())).delete().catch(()=>{});
  }
});

test('Firestore rules emulator: scoped recorder cannot force an expense into APPROVED',{skip:!enabled},async()=>{
  const farmId=String(121000+Math.floor(Math.random()*10000)),project='demo-farmos',firestore=process.env.FIRESTORE_EMULATOR_HOST,auth=process.env.FIREBASE_AUTH_EMULATOR_HOST;
  const authResult=await fetch(`http://${auth}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key`,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({email:`fix121-${Date.now()}@example.test`,password:'test-password-121',returnSecureToken:true})});
  const account=await authResult.json();assert.equal(authResult.ok,true,JSON.stringify(account));
  const base=`http://${firestore}/v1/projects/${project}/databases/(default)/documents`;
  const profile={fields:{farmId:{stringValue:farmId},isActive:{booleanValue:true},role:{stringValue:'MANAGER'},businessRoles:{arrayValue:{values:[{stringValue:'FARM_DIRECTOR'}]}}}};
  const profileResponse=await fetch(`${base}/users/${account.localId}`,{method:'PATCH',headers:{authorization:'Bearer owner','content-type':'application/json'},body:JSON.stringify(profile)});
  assert.equal(profileResponse.ok,true,await profileResponse.text());
  const expenseId='scoped-route-proof';const resource={fields:{id:{stringValue:expenseId},farmId:{integerValue:farmId},categoryKey:{stringValue:'FARM_INPUTS'},accountCode:{stringValue:'604'},supplierId:{stringValue:'supplier-1'},payeeName:{stringValue:'Seed supplier'},amountHt:{integerValue:'40000'},vatAmount:{integerValue:'0'},amountTtc:{integerValue:'40000'},state:{stringValue:'SUBMITTED'},recorderUid:{stringValue:account.localId},recorderCapacity:{stringValue:'FARM_DIRECTOR'},attachmentRefs:{arrayValue:{values:[{mapValue:{fields:{path:{stringValue:`farms/${farmId}/expense_attachments/${expenseId}/receipt.pdf`}}}}]}},approvals:{arrayValue:{values:[]}},simulation:{booleanValue:false},payOnApproval:{booleanValue:false},paymentMethod:{stringValue:'BANK'},paymentReference:{stringValue:''},paymentValueDate:{stringValue:''},capitalTreatment:{stringValue:'EXPENSE'},autoApprovalRuleVersion:{stringValue:'E2'}}};
  const recordUrl=`${base}/farms/${farmId}/expense_records/${expenseId}`;
  try{
    const create=await fetch(recordUrl,{method:'PATCH',headers:{authorization:`Bearer ${account.idToken}`,'content-type':'application/json'},body:JSON.stringify(resource)});
    assert.equal(create.ok,true,await create.text());
    const attach={fields:{
      attachmentRefs:{arrayValue:{values:[{mapValue:{fields:{path:{stringValue:`farms/${farmId}/expense_attachments/${expenseId}/receipt-v2.pdf`}}}}]}},
      history:{arrayValue:{values:[{mapValue:{fields:{
        id:{stringValue:'receipt-v2'},type:{stringValue:'RECEIPT_ATTACHED'},uid:{stringValue:account.localId},capacity:{stringValue:'FARM_DIRECTOR'},
        at:{integerValue:String(Date.now())},text:{stringValue:'Receipt attached'},reason:{stringValue:''},changes:{mapValue:{fields:{receipt:{stringValue:'receipt-v2.pdf'}}}}
      }}}]}}
    }};
    const attachResponse=await fetch(`${recordUrl}?updateMask.fieldPaths=attachmentRefs&updateMask.fieldPaths=history&updateMask.fieldPaths=updatedAt`,{method:'PATCH',headers:{authorization:`Bearer ${account.idToken}`,'content-type':'application/json'},body:JSON.stringify(attach)});
    assert.equal(attachResponse.ok,true,await attachResponse.text());
    const edit={fields:{amountTtc:{integerValue:'30000'}}};
    const editDenied=await fetch(`${recordUrl}?updateMask.fieldPaths=amountTtc`,{method:'PATCH',headers:{authorization:`Bearer ${account.idToken}`,'content-type':'application/json'},body:JSON.stringify(edit)});
    assert.equal(editDenied.status,403,'recorder cannot silently edit a submitted expense');
    const force={fields:{state:{stringValue:'APPROVED'},autoApproved:{booleanValue:true},reference:{stringValue:'EXP-2027-0001'}}};
    const denied=await fetch(`${recordUrl}?updateMask.fieldPaths=state&updateMask.fieldPaths=autoApproved&updateMask.fieldPaths=reference`,{method:'PATCH',headers:{authorization:`Bearer ${account.idToken}`,'content-type':'application/json'},body:JSON.stringify(force)});
    assert.equal(denied.status,403,'recorder cannot approve, assign a reference, or set autoApproved');
    const prematureReverse=await fetch(`${recordUrl}?updateMask.fieldPaths=state`,{method:'PATCH',headers:{authorization:`Bearer ${account.idToken}`,'content-type':'application/json'},body:JSON.stringify({fields:{state:{stringValue:'REVERSED'}}})});
    assert.equal(prematureReverse.status,403,'submitted expenses must be returned or rejected, not reversed');
    const chiefAuthResult=await fetch(`http://${auth}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key`,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({email:`fix123-chief-${Date.now()}@example.test`,password:'test-password-123',returnSecureToken:true})});
    const chief=await chiefAuthResult.json();assert.equal(chiefAuthResult.ok,true,JSON.stringify(chief));
    await fetch(`${base}/users/${chief.localId}`,{method:'PATCH',headers:{authorization:'Bearer owner','content-type':'application/json'},body:JSON.stringify({fields:{farmId:{stringValue:farmId},isActive:{booleanValue:true},role:{stringValue:'CEO'},businessRoles:{arrayValue:{values:[]}}}})});
    const chiefEdit=await fetch(`${recordUrl}?updateMask.fieldPaths=amountTtc`,{method:'PATCH',headers:{authorization:`Bearer ${chief.idToken}`,'content-type':'application/json'},body:JSON.stringify({fields:{amountTtc:{integerValue:'30000'}}})});
    assert.equal(chiefEdit.status,403,'chief can decide a submitted expense but cannot edit its amount');
    await fetch(recordUrl,{method:'PATCH',headers:{authorization:'Bearer owner','content-type':'application/json'},body:JSON.stringify({fields:{state:{stringValue:'APPROVED'}}})});
    const reverse={fields:{
      state:{stringValue:'REVERSED'},reversalReason:{stringValue:'Seed typo correction'},reversedByUid:{stringValue:chief.localId},
      reversedAt:{integerValue:String(Date.now())},updatedAt:{integerValue:String(Date.now())},
      history:{arrayValue:{values:[{mapValue:{fields:{
        id:{stringValue:'reverse-v1'},type:{stringValue:'REVERSED'},uid:{stringValue:chief.localId},capacity:{stringValue:'CEO'},
        at:{integerValue:String(Date.now())},text:{stringValue:'Expense reversed'},reason:{stringValue:'Seed typo correction'},changes:{mapValue:{fields:{}}}
      }}}]}}
    }};
    const reversed=await fetch(`${recordUrl}?updateMask.fieldPaths=state&updateMask.fieldPaths=reversalReason&updateMask.fieldPaths=reversedByUid&updateMask.fieldPaths=reversedAt&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=history`,{method:'PATCH',headers:{authorization:`Bearer ${chief.idToken}`,'content-type':'application/json'},body:JSON.stringify(reverse)});
    assert.equal(reversed.ok,true,await reversed.text());
    const ownId=`${expenseId}-chief-own`,ownUrl=`${base}/farms/${farmId}/expense_records/${ownId}`;
    const ownRecord=JSON.parse(JSON.stringify(resource));ownRecord.fields.id={stringValue:ownId};ownRecord.fields.recorderUid={stringValue:chief.localId};ownRecord.fields.state={stringValue:'APPROVED'};
    await fetch(ownUrl,{method:'PATCH',headers:{authorization:'Bearer owner','content-type':'application/json'},body:JSON.stringify(ownRecord)});
    const ownReverse=await fetch(`${ownUrl}?updateMask.fieldPaths=state&updateMask.fieldPaths=reversalReason&updateMask.fieldPaths=reversedByUid&updateMask.fieldPaths=reversedAt&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=history`,{method:'PATCH',headers:{authorization:`Bearer ${chief.idToken}`,'content-type':'application/json'},body:JSON.stringify(reverse)});
    assert.equal(ownReverse.status,403,'a chief cannot reverse an expense they recorded');
  }finally{
    await fetch(recordUrl,{method:'DELETE',headers:{authorization:'Bearer owner'}});
    await fetch(`${base}/farms/${farmId}/expense_records/${expenseId}-chief-own`,{method:'DELETE',headers:{authorization:'Bearer owner'}});
    await fetch(`${base}/users/${account.localId}`,{method:'DELETE',headers:{authorization:'Bearer owner'}});
  }
});

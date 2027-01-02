const test=require('node:test');
const assert=require('node:assert/strict');
const {eligible,route,attachmentPaths,refusalReason,uuidFor}=require('./expense-auto-approval');
function row(overrides={}){return {state:'SUBMITTED',amountTtc:50000,noReceiptDeclared:false,categoryKey:'FUEL_LUBRICANTS',attachmentRefs:[{path:'farms/7/expense_attachments/e1/receipt.pdf'}],autoApprovalRuleVersion:'E2',...overrides};}

test('auto approval requires a fresh submission marker and the receipt-backed amount/category rule',()=>{
  assert.equal(eligible(row()),true);
  assert.equal(eligible(row({autoApprovalRuleVersion:''})),false,'older waiting records are never swept');
  assert.equal(eligible(row({state:'APPROVED'})),false);
  assert.equal(eligible(row({amountTtc:50001})),false);
  assert.equal(eligible(row({noReceiptDeclared:true})),false);
  assert.equal(eligible(row({categoryKey:'OTHER'})),false);
  assert.equal(eligible(row({categoryKey:'FOUNDER_REIMBURSEMENT'})),false);
});

test('a corrected copy of a rejected expense waits for one chief and cannot auto approve',()=>{
  const corrected=row({correctionOfId:'rejected-original'});
  assert.equal(eligible(corrected),false);
  assert.equal(route(corrected,true),'SINGLE');
  assert.equal(refusalReason(corrected),'corrected_rejected_expense');
});

test('approval route boundary classification is stable',()=>{
  const receipt=true;
  assert.equal(route(row({amountTtc:50000}),receipt),'AUTO');
  assert.equal(route(row({amountTtc:50000,noReceiptDeclared:true}),receipt),'NO_RECEIPT');
  assert.equal(route(row({amountTtc:50001}),receipt),'SINGLE');
  assert.equal(route(row({amountTtc:500000}),receipt),'SINGLE');
  assert.equal(route(row({amountTtc:500001}),receipt),'DUAL');
  assert.equal(route(row({amountTtc:45000,categoryKey:'OTHER'}),receipt),'EXCLUDED_CATEGORY');
  assert.equal(route(row({amountTtc:40000}),false),'RECEIPT_PENDING');
});

test('recurring template evidence keeps its draft on a chief route and out of auto approval',()=>{
  const recurring=row({recurringTemplateId:'template-1',autoApprovalRuleVersion:'E2|r=25000|a=50000|ca=1|e=1|rg=27000'});
  assert.equal(eligible(recurring),false);
  assert.equal(route(recurring,true),'SINGLE');
  assert.equal(refusalReason(recurring),'recurring_template_requires_chief_review');
});

test('receipt object paths are restricted to this exact farm and expense',()=>{
  assert.deepEqual(attachmentPaths(row(),7,'e1'),['farms/7/expense_attachments/e1/receipt.pdf']);
  assert.deepEqual(attachmentPaths(row({attachmentRefs:[{path:'farms/8/expense_attachments/e1/x'}]}),7,'e1'),[]);
  assert.equal(uuidFor('7:EXPENSE:e1'),uuidFor('7:EXPENSE:e1'));
});

test('legacy receipt refs derive the same stable path as the Android client',()=>{
  assert.deepEqual(attachmentPaths(row({attachmentRefs:[{storageId:'abc-123',name:'receipt photo.png'}]}),7,'e1'),['farms/7/expense_attachments/e1/abc-123-receipt_photo.png']);
  assert.equal(refusalReason(row({autoApprovalRuleVersion:''})),'pre_marker_submission');
});

test('a replacement receipt supersedes the old path without requiring its lost local file',()=>{
  const replacement=row({attachmentRefs:[
    {path:'farms/7/expense_attachments/e1/old.pdf',supersededAt:10},
    {path:'farms/7/expense_attachments/e1/new.pdf'}
  ]});
  assert.deepEqual(attachmentPaths(replacement,7,'e1'),['farms/7/expense_attachments/e1/new.pdf']);
});

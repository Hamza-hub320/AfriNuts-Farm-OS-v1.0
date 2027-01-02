const crypto=require('node:crypto');

function policy(row){
  const defaults={receipt:25000,supplier:100000,auto:50000,single:500000,capital:500000};
  for(const part of String(row?.autoApprovalRuleVersion||'').split('|').slice(1)){const [key,raw]=part.split('=');const value=Number(raw);if(Number.isSafeInteger(value)&&value>=0){if(key==='r')defaults.receipt=value;else if(key==='p')defaults.supplier=value;else if(key==='a')defaults.auto=value;else if(key==='s')defaults.single=value;else if(key==='c')defaults.capital=value;}}
  return defaults;
}
function hasSubmissionMarker(row){return String(row?.autoApprovalRuleVersion||'').startsWith('E2');}
function recurringEvidenceRequired(row){return String(row?.autoApprovalRuleVersion||'').split('|').includes('e=1');}
function eligible(row){
  const category=String(row?.categoryKey||'').toUpperCase();
  return row?.state==='SUBMITTED'&&hasSubmissionMarker(row)&&Number.isInteger(row.amountTtc)
    &&row.amountTtc>0&&row.amountTtc<=policy(row).auto&&!row.noReceiptDeclared&&!recurringEvidenceRequired(row)
    &&!String(row?.correctionOfId||'').trim()
    &&category!=='OTHER'&&!category.includes('FOUNDER')&&!category.includes('REIMBURSE');
}
function uuidFor(name){
  const b=crypto.createHash('md5').update(name,'utf8').digest();b[6]=(b[6]&0x0f)|0x30;b[8]=(b[8]&0x3f)|0x80;
  const h=b.toString('hex');return `${h.slice(0,8)}-${h.slice(8,12)}-${h.slice(12,16)}-${h.slice(16,20)}-${h.slice(20,32)}`;
}
function dayStart(value){
  const match=/^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value||''));
  return match?Date.UTC(Number(match[1]),Number(match[2])-1,Number(match[3])):Date.now();
}
function line(code,name,label,debit,credit,lotRef='',subledgerRef=''){
  return {code,name,label,debit,credit,lotRef:lotRef||'',subledgerRef:subledgerRef||'',programme:''};
}
function attachmentPaths(row,farmId,expenseId){
  if(!Array.isArray(row?.attachmentRefs)||row.attachmentRefs.length===0)return [];
  const prefix=`farms/${farmId}/expense_attachments/${expenseId}/`;
  return row.attachmentRefs.filter(ref=>ref&&ref.supersededAt==null).map(ref=>{
    if(typeof ref.path==='string'&&ref.path.trim())return ref.path.trim();
    const raw=String(ref.name||'receipt');let safe=raw.replace(/[^A-Za-z0-9._-]/g,'_');if(!safe)safe='receipt';
    const storageId=String(ref.storageId||'').trim();return `${prefix}${storageId?`${storageId}-`:''}${safe}`;
  }).filter(path=>path.startsWith(prefix)&&path.length>prefix.length);
}
function refusalReason(row){
  if(!row)return 'record_missing';
  if(row.state!=='SUBMITTED')return `state_${String(row.state||'unknown').toLowerCase()}`;
  if(!hasSubmissionMarker(row))return 'pre_marker_submission';
  if(String(row.correctionOfId||'').trim())return 'corrected_rejected_expense';
  if(!Number.isInteger(row.amountTtc)||row.amountTtc<=0)return 'invalid_amount';
  if(row.amountTtc>policy(row).auto)return 'above_auto_limit';
  if(row.noReceiptDeclared)return 'no_receipt_declared';
  if(recurringEvidenceRequired(row))return 'recurring_template_requires_chief_review';
  const category=String(row.categoryKey||'').toUpperCase();
  if(category==='OTHER'||category.includes('FOUNDER')||category.includes('REIMBURSE'))return 'excluded_category';
  if(!Array.isArray(row.attachmentRefs)||row.attachmentRefs.filter(ref=>ref&&ref.supersededAt==null).length===0)return 'receipt_missing';
  return '';
}
function route(row,receiptVerified){
  const category=String(row?.categoryKey||'').toUpperCase();
  if(Number(row?.amountTtc)>policy(row).single)return 'DUAL';
  if(String(row?.correctionOfId||'').trim())return 'SINGLE';
  if(category==='OTHER'||category.includes('FOUNDER')||category.includes('REIMBURSE'))return 'EXCLUDED_CATEGORY';
  if(row?.noReceiptDeclared||!Array.isArray(row?.attachmentRefs)||row.attachmentRefs.length===0)return 'NO_RECEIPT';
  if(recurringEvidenceRequired(row))return 'SINGLE';
  if(Number(row?.amountTtc)>policy(row).auto)return 'SINGLE';
  return receiptVerified?'AUTO':'RECEIPT_PENDING';
}
async function verifiedPaths(bucket,row,farmId,expenseId){
  const paths=attachmentPaths(row,farmId,expenseId);
  const activeRefs=(Array.isArray(row?.attachmentRefs)?row.attachmentRefs:[]).filter(ref=>ref&&ref.supersededAt==null);
  if(paths.length===0||paths.length!==activeRefs.length)return [];
  for(const path of paths){const [exists]=await bucket.file(path).exists();if(!exists)return [];}
  return paths;
}
async function maxJournalNumber(collection,journal,year){
  const snap=await collection.where('journal','==',journal).get();let max=0;
  for(const doc of snap.docs){const number=String(doc.data().number||'');const prefix=`${journal}-${year}-`;if(number.startsWith(prefix))max=Math.max(max,Number(number.slice(prefix.length))||0);}
  return max;
}
async function autoApproveExpense({db,bucket,farmId,expenseId,at=Date.now()}){
  const farm=db.collection('farms').doc(String(farmId));
  const recordRef=farm.collection('expense_records').doc(String(expenseId));
  const first=await recordRef.get();if(!first.exists){console.info('Expense auto-approval held',{expenseId:String(expenseId),reason:'record_missing'});return false;}
  const row=first.data();const reason=refusalReason(row);if(reason){console.info('Expense auto-approval held',{expenseId:String(expenseId),reason});return false;}
  const activeRefs=(Array.isArray(row.attachmentRefs)?row.attachmentRefs:[]).filter(ref=>ref&&ref.supersededAt==null);
  const paths=await verifiedPaths(bucket,row,farmId,expenseId);if(paths.length===0){const allPaths=attachmentPaths(row,farmId,expenseId);const held=allPaths.length!==activeRefs.length?'attachment_path_missing':'receipt_object_not_verified';console.info('Expense auto-approval held',{expenseId:String(expenseId),reason:held,activeRefs:activeRefs.length,derivedPaths:allPaths.length});return false;}
  const submittedAt=Number(row.submittedAt)||at;const referenceYear=new Date(submittedAt).getUTCFullYear();
  const expenseSequence=farm.collection('expense_sequences').doc(String(referenceYear));
  const journalCollection=farm.collection('journal_entries');
  const expenseJournalId=uuidFor(`${farmId}:EXPENSE:${expenseId}`);
  const expenseJournalRef=journalCollection.doc(expenseJournalId);
  const expenseDate=dayStart(row.incurredDate);const expenseFiscalYear=new Date(expenseDate).getUTCFullYear();
  const expenseCounter=farm.collection('finance_counters').doc(`journal-ACH-${expenseFiscalYear}`);
  const expensePaymentId=uuidFor(`${farmId}:EXPENSE_PAYMENT:${expenseId}`);
  const paymentRef=farm.collection('expense_payments').doc(expensePaymentId);
  const payOnApproval=!!row.payOnApproval;
  const paymentDate=String(row.paymentValueDate||row.incurredDate||new Date(at).toISOString().slice(0,10));
  const paymentEntryId=uuidFor(`${farmId}:EXPENSE_PAYMENT:${expensePaymentId}`);
  const paymentJournalRef=journalCollection.doc(paymentEntryId);
  const paymentDateMs=dayStart(paymentDate),paymentFiscalYear=new Date(paymentDateMs).getUTCFullYear();
  const paymentCounter=farm.collection('finance_counters').doc(`journal-BPK-${paymentFiscalYear}`);
  const [expenseExistingMax,paymentExistingMax]=await Promise.all([
    maxJournalNumber(journalCollection,'ACH',expenseFiscalYear),
    payOnApproval?maxJournalNumber(journalCollection,'BPK',paymentFiscalYear):Promise.resolve(0)
  ]);
  const result=await db.runTransaction(async tx=>{
    const currentSnap=await tx.get(recordRef);if(!currentSnap.exists)return false;
    const current=currentSnap.data();if(!eligible(current))return false;
    const [seqSnap,journalSnap,paymentSnap,paymentJournalSnap,expenseCounterSnap,paymentCounterSnap]=await Promise.all([
      tx.get(expenseSequence),tx.get(expenseJournalRef),payOnApproval?tx.get(paymentRef):Promise.resolve(null),
      payOnApproval?tx.get(paymentJournalRef):Promise.resolve(null),tx.get(expenseCounter),
      payOnApproval?tx.get(paymentCounter):Promise.resolve(null)
    ]);
    const categoryKey=String(current.categoryKey||'');
    const categorySnap=categoryKey?await tx.get(farm.collection('expense_categories').doc(categoryKey)):null;
    const categoryName=String(categorySnap?.data()?.name||categoryKey.toLowerCase().replace(/_/g,' ').replace(/\b\w/g,c=>c.toUpperCase())||'Expense');
    const reference=String(current.reference||'')||`EXP-${referenceYear}-${String(Math.max(1,Number(seqSnap.data()?.next)||1)).padStart(4,'0')}`;
    const approvalEvents=Array.isArray(current.approvals)?current.approvals.slice():[];
    approvalEvents.push({uid:'system:auto-approval',capacity:'SYSTEM',at,action:'AUTO_APPROVED',rule:'Auto-approved ≤50,000 with receipt',recorderUid:current.recorderUid||'',amountTtc:current.amountTtc,receiptReference:paths.join(', ')});
    const cost=Number(current.amountHt)||0,vat=Number(current.vatAmount)||0,total=Number(current.amountTtc)||0;
    const expenseLines=[];if(cost>0){const capital=current.capitalTreatment==='ASSET';expenseLines.push(line(capital?'218':String(current.accountCode||'605'),capital?'Equipment / fixed asset':categoryName,`${capital?'Capitalised asset · ': 'Expense · '}${categoryName}`,cost,0,current.allocationLotRef,current.supplierId||current.payeeName));}
    if(vat>0)expenseLines.push(line('445','Recoverable VAT','VAT · accountant validation',vat,0,'',current.supplierId||current.payeeName));
    expenseLines.push(line('401','We owe suppliers',`Fournisseurs · ${current.payeeName||''}`,0,total,current.allocationLotRef,current.supplierId||current.payeeName));
    const expenseDebit=expenseLines.reduce((sum,x)=>sum+x.debit,0),expenseCredit=expenseLines.reduce((sum,x)=>sum+x.credit,0);
    if(expenseLines.length<2||expenseDebit<=0||expenseDebit!==expenseCredit)throw new Error('Unbalanced auto-approval journal rejected');
    const expenseNumber=Math.max(Number(expenseCounterSnap.data()?.sequence)||0,expenseExistingMax)+1;
    const writesAt=Math.max(at,Number(current.updatedAt||0)+1);
    const expenseJournal={id:expenseJournalId,kind:'JOURNAL',farmId:Number(farmId),number:`ACH-${expenseFiscalYear}-${String(expenseNumber).padStart(3,'0')}`,journal:'ACH',fiscalYear:expenseFiscalYear,date:expenseDate,postedAt:writesAt,narration:`${categoryName} · ${current.payeeName||''} · incurred ${current.incurredDate||''}`,sourceId:`EXPENSE:${expenseId}`,sourceKind:'EXPENSE_APPROVAL',actor:'Farm OS',capacity:'System event',reversesId:'',reason:'',total:expenseDebit,debitTotal:expenseDebit,creditTotal:expenseCredit,simulation:!!current.simulation,manual:false,lines:expenseLines};
    let payment=null,paymentJournal=null,paymentNumber=0;
    if(payOnApproval&&total>0){
      paymentNumber=Math.max(Number(paymentCounterSnap.data()?.sequence)||0,paymentExistingMax)+1;
      const cash=String(current.paymentMethod||'BANK')==='CASH';const account=cash?'571':'521';
      const paymentLines=[line('401','We owe suppliers',`Payment · ${current.payeeName||''}`,total,0,'',current.supplierId||current.payeeName),line(account,'Bank / cash',`Payment reference · ${current.paymentReference||''}`,0,total,'',current.supplierId||current.payeeName)];
      payment={id:expensePaymentId,farmId:Number(farmId),expenseId:String(expenseId),supplierId:current.supplierId||'',payeeName:current.payeeName||'',kind:'EXPENSE_PAYMENT',amount:total,method:current.paymentMethod||'BANK',accountCode:account,reference:current.paymentReference||'',valueDate:paymentDate,attachmentRefs:[],recordedByUid:'system:auto-approval',recordedByCapacity:'SYSTEM',journalEntryId:paymentEntryId,reversalOfId:'',simulation:!!current.simulation,createdAt:writesAt,updatedAt:writesAt};
      paymentJournal={id:paymentEntryId,kind:'JOURNAL',farmId:Number(farmId),number:`BPK-${paymentFiscalYear}-${String(paymentNumber).padStart(3,'0')}`,journal:'BPK',fiscalYear:paymentFiscalYear,date:paymentDateMs,postedAt:writesAt,narration:`Payment with expense approval · ${current.payeeName||''}`,sourceId:`EXPENSE_PAYMENT:${expensePaymentId}`,sourceKind:'EXPENSE_PAYMENT',actor:'Farm OS',capacity:'System event',reversesId:'',reason:'',total,debitTotal:total,creditTotal:total,simulation:!!current.simulation,manual:false,lines:paymentLines};
    }
    if(!journalSnap.exists)tx.create(expenseJournalRef,expenseJournal);
    if(!expenseCounterSnap.exists||expenseNumber>(Number(expenseCounterSnap.data()?.sequence)||0))tx.set(expenseCounter,{id:expenseCounter.id,journal:'ACH',fiscalYear:expenseFiscalYear,sequence:expenseNumber,updatedAt:writesAt});
    if(payOnApproval){
      if(!paymentSnap.exists)tx.create(paymentRef,payment);
      if(!paymentJournalSnap.exists)tx.create(paymentJournalRef,paymentJournal);
      if(!paymentCounterSnap.exists||paymentNumber>(Number(paymentCounterSnap.data()?.sequence)||0))tx.set(paymentCounter,{id:paymentCounter.id,journal:'BPK',fiscalYear:paymentFiscalYear,sequence:paymentNumber,updatedAt:writesAt});
    }
    const next=seqSnap.exists?Math.max(Number(seqSnap.data()?.next)||1,Number(String(reference).split('-').pop())+1):Number(String(reference).split('-').pop())+1;
    tx.set(expenseSequence,{next},{merge:true});
    const history=Array.isArray(current.history)?current.history.slice():[];
    history.push({id:uuidFor(`${farmId}:EXPENSE_RECEIPT_VERIFIED:${expenseId}`),type:'RECEIPT_UPLOADED',uid:'system:storage-verification',capacity:'SYSTEM',at:writesAt,text:'Receipt upload verified',reason:''});
    history.push({id:uuidFor(`${farmId}:EXPENSE_AUTO_APPROVED:${expenseId}`),type:'AUTO_APPROVED',uid:'system:auto-approval',capacity:'SYSTEM',at:writesAt,text:'Expense auto-approved with receipt',reason:'Auto-approved up to 50,000 FCFA with receipt',changes:{amount:String(total)}});
    tx.update(recordRef,{state:'APPROVED',reference,autoApproved:true,autoReviewReviewedAt:0,autoReviewReviewedBy:'',journalEntryId:expenseJournalId,approvals:approvalEvents,history,updatedAt:writesAt});
    return true;
  });
  if(!result){const latest=await recordRef.get();console.info('Expense auto-approval held',{expenseId:String(expenseId),reason:refusalReason(latest.exists?latest.data():null)||'state_changed_during_check'});}
  return result;
}
module.exports={hasSubmissionMarker,recurringEvidenceRequired,eligible,route,attachmentPaths,verifiedPaths,refusalReason,uuidFor,autoApproveExpense,policy};

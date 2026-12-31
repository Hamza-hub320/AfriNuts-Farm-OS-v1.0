const test = require('node:test');
const assert = require('node:assert/strict');
const { initializeApp, getApps } = require('firebase-admin/app');
const { getFirestore } = require('firebase-admin/firestore');
const { reverseExpense } = require('./expense-reversal');

const enabled = !!process.env.FIRESTORE_EMULATOR_HOST;
test('Firestore emulator: reversal and recognition/payment mirrors commit atomically and idempotently', { skip: !enabled }, async () => {
  const app = getApps()[0] || initializeApp({ projectId: 'demo-farmos' });
  const db = getFirestore(app), farmId = String(123000 + Math.floor(Math.random() * 10000));
  const farm = db.collection('farms').doc(farmId), expenseId = `reverse-${Date.now()}`;
  const approvalId = `approval-${expenseId}`, paymentId = `payment-${expenseId}`;
  const expense = farm.collection('expense_records').doc(expenseId);
  const approval = farm.collection('journal_entries').doc(approvalId), paymentEntry = farm.collection('journal_entries').doc(`entry-${paymentId}`);
  const payment = farm.collection('expense_payments').doc(paymentId);
  const line = (code, debit, credit) => ({ code, name: code, label: code, debit, credit, lotRef: 'LOT-123', subledgerRef: 'supplier-7', programme: 'NDC' });
  const journal = (id, sourceId, journalName, lines, total) => ({ id, kind: 'JOURNAL', farmId: Number(farmId), number: `${journalName}-2026-001`, journal: journalName, fiscalYear: 2026, date: 1, postedAt: 1, narration: 'Original', sourceId, sourceKind: 'EXPENSE', actor: 'Seed', capacity: 'System', reversesId: '', reason: '', total, debitTotal: total, creditTotal: total, simulation: true, manual: false, lines });
  try {
    await expense.set({ id: expenseId, farmId: Number(farmId), reference: 'EXP-2026-0001', state: 'PAID', recorderUid: 'recorder-1', simulation: true, history: [] });
    await approval.set(journal(approvalId, `EXPENSE:${expenseId}`, 'ACH', [line('612', 40000, 0), line('401', 0, 40000)], 40000));
    await paymentEntry.set(journal(`entry-${paymentId}`, `EXPENSE_PAYMENT:${paymentId}`, 'BNK', [line('401', 10000, 0), line('521', 0, 10000)], 10000));
    await payment.set({ id: paymentId, expenseId, amount: 10000, journalEntryId: paymentEntry.id, accountCode: '521' });
    const first = await reverseExpense({ db, farmId, expenseId, actorUid: 'chief-1', actorName: 'Chief', capacity: 'CEO', reason: 'Wrong amount' });
    assert.equal(first.reversed, true);
    const stored = (await expense.get()).data(); assert.equal(stored.state, 'REVERSED'); assert.equal(stored.reversalReason, 'Wrong amount');
    assert.equal(stored.history[0].uid, 'chief-1'); assert.equal(stored.history[0].reason, 'Wrong amount');
    const mirrors = await farm.collection('journal_entries').where('sourceKind', '==', 'EXPENSE_REVERSAL').get();
    assert.equal(mirrors.size, 2);
    const recognitionMirror = mirrors.docs.find(doc => doc.data().sourceId === `EXPENSE_REVERSAL:${expenseId}`).data();
    assert.equal(recognitionMirror.lines[0].debit, 0); assert.equal(recognitionMirror.lines[0].credit, 40000);
    assert.equal(recognitionMirror.lines[0].lotRef, 'LOT-123'); assert.equal(recognitionMirror.lines[1].subledgerRef, 'supplier-7');
    assert.equal(recognitionMirror.simulation, true);
    const paymentMirror = mirrors.docs.find(doc => doc.data().sourceId === `EXPENSE_PAYMENT_REVERSAL:${paymentId}`).data();
    assert.equal(paymentMirror.lines[0].credit, 10000); assert.equal(paymentMirror.lines[1].debit, 10000);
    assert.equal(paymentMirror.lines[1].code, '521');
    const retry = await reverseExpense({ db, farmId, expenseId, actorUid: 'chief-1', actorName: 'Chief', capacity: 'CEO', reason: 'Wrong amount' });
    assert.equal(retry.alreadyReversed, true);
    assert.equal((await farm.collection('journal_entries').where('sourceKind', '==', 'EXPENSE_REVERSAL').get()).size, 2);
    const ownId = `${expenseId}-own`, ownRef = farm.collection('expense_records').doc(ownId);
    await ownRef.set({ id: ownId, farmId: Number(farmId), state: 'APPROVED', recorderUid: 'chief-1' });
    await assert.rejects(reverseExpense({ db, farmId, expenseId: ownId, actorUid: 'chief-1', capacity: 'CEO', reason: 'Own expense' }), /other chief/);
    assert.equal((await ownRef.get()).data().state, 'APPROVED');
    await ownRef.delete();
  } finally {
    const [expenseDocs, journalDocs, paymentDocs, counters] = await Promise.all([
      farm.collection('expense_records').get(), farm.collection('journal_entries').get(),
      farm.collection('expense_payments').get(), farm.collection('finance_counters').get(),
    ]);
    await Promise.all([...expenseDocs.docs, ...journalDocs.docs, ...paymentDocs.docs, ...counters.docs].map(doc => doc.ref.delete()));
  }
});

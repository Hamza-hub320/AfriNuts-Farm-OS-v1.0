const crypto = require('node:crypto');

function documentId(farmId, sourceId) {
  const bytes = crypto.createHash('md5').update(`${farmId}:${sourceId}`).digest();
  bytes[6] = (bytes[6] & 0x0f) | 0x30;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = bytes.toString('hex');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

async function reverseExpense({ db, farmId, expenseId, actorUid, actorName = '', capacity, reason }) {
  const why = String(reason || '').trim();
  if (!why) throw new Error('Enter a reason before reversing this expense.');
  if (!['CEO', 'CFO'].includes(capacity)) throw new Error('Only a chief can reverse an expense.');
  const farm = db.collection('farms').doc(String(farmId));
  const recordRef = farm.collection('expense_records').doc(String(expenseId));
  return db.runTransaction(async tx => {
    const recordSnap = await tx.get(recordRef);
    if (!recordSnap.exists) throw new Error('This expense has not synced yet.');
    const record = recordSnap.data();
    if (record.state === 'REVERSED') return { reversed: true, alreadyReversed: true, mirrorEntryIds: [documentId(farmId, `EXPENSE_REVERSAL:${expenseId}`)] };
    if (!['APPROVED', 'PAID'].includes(record.state)) throw new Error('Only an approved or paid expense can be reversed.');
    if (record.recorderUid === actorUid) throw new Error('You recorded this expense — the other chief must reverse it.');

    const paymentQuery = farm.collection('expense_payments').where('expenseId', '==', String(expenseId));
    const paymentSnap = await tx.get(paymentQuery);
    const sourceQueries = [
      farm.collection('journal_entries').where('sourceId', '==', `EXPENSE:${expenseId}`),
      ...paymentSnap.docs.map(doc => farm.collection('journal_entries').where('sourceId', '==', `EXPENSE_PAYMENT:${doc.id}`)),
    ];
    const sourceResults = await Promise.all(sourceQueries.map(query => tx.get(query)));
    const originals = new Map();
    for (const result of sourceResults) for (const doc of result.docs) originals.set(doc.id, doc);
    if (!sourceResults[0].docs.length) throw new Error('The approval journal has not synced yet. Try the reversal again after it appears.');
    for (const payment of paymentSnap.docs) {
      const paymentData = payment.data();
      if (paymentData.journalEntryId && !originals.has(paymentData.journalEntryId)) {
        const doc = await tx.get(farm.collection('journal_entries').doc(paymentData.journalEntryId));
        if (doc.exists) originals.set(doc.id, doc);
      }
    }

    const at = Date.now();
    const plans = [...originals.values()].map(originalSnap => {
      const original = originalSnap.data();
      const payment = paymentSnap.docs.find(doc => doc.data().journalEntryId === originalSnap.id
        || original.sourceId === `EXPENSE_PAYMENT:${doc.id}`);
      const sourceId = payment ? `EXPENSE_PAYMENT_REVERSAL:${payment.id}` : `EXPENSE_REVERSAL:${expenseId}`;
      const id = documentId(farmId, sourceId);
      const lines = (Array.isArray(original.lines) ? original.lines : []).map(line => ({
        ...line, debit: Number(line.credit) || 0, credit: Number(line.debit) || 0,
      }));
      const total = lines.reduce((sum, line) => sum + line.debit, 0);
      const credits = lines.reduce((sum, line) => sum + line.credit, 0);
      if (lines.length < 2 || total <= 0 || total !== credits) throw new Error('A balanced original journal is required before reversal.');
      return { original, sourceId, id, lines, total, journal: original.journal || 'OD', year: new Date(at).getFullYear() };
    });
    const reversalRefs = plans.map(plan => farm.collection('journal_entries').doc(plan.id));
    const reversalSnaps = await Promise.all(reversalRefs.map(ref => tx.get(ref)));
    const groups = new Map();
    for (const plan of plans) if (!groups.has(`${plan.journal}-${plan.year}`)) groups.set(`${plan.journal}-${plan.year}`, { journal: plan.journal, year: plan.year });
    for (const group of groups.values()) group.ref = farm.collection('finance_counters').doc(`journal-${group.journal}-${group.year}`);
    const counterSnaps = await Promise.all([...groups.values()].map(group => tx.get(group.ref)));
    const missingCounters = [...groups.values()].filter((group, i) => !counterSnaps[i].exists);
    const existingQueries = await Promise.all(missingCounters.map(group => tx.get(
      farm.collection('journal_entries').where('journal', '==', group.journal).where('fiscalYear', '==', group.year))));
    missingCounters.forEach((group, i) => {
      group.sequence = existingQueries[i].docs.reduce((max, doc) => {
        const suffix = Number(String(doc.data().number || '').split('-').pop());
        return Number.isFinite(suffix) ? Math.max(max, suffix) : max;
      }, 0);
    });
    [...groups.values()].forEach((group, i) => { if (counterSnaps[i].exists) group.sequence = Number(counterSnaps[i].data().sequence) || 0; });

    const history = Array.isArray(record.history) ? [...record.history] : [];
    history.push({ id: `reversed-${at}`, type: 'REVERSED', uid: actorUid, capacity, at,
      text: 'Expense reversed', reason: why, changes: {} });
    plans.forEach((plan, i) => {
      if (reversalSnaps[i].exists) return;
      const group = groups.get(`${plan.journal}-${plan.year}`);
      group.sequence++;
      const number = `${plan.journal}-${plan.year}-${String(group.sequence).padStart(3, '0')}`;
      tx.create(reversalRefs[i], {
        id: plan.id, kind: 'JOURNAL', farmId: Number(farmId), number, journal: plan.journal,
        fiscalYear: plan.year, date: at, postedAt: at, narration: `Reversal of expense ${record.reference || expenseId} · ${why}`,
        sourceId: plan.sourceId, sourceKind: 'EXPENSE_REVERSAL', actor: actorName, capacity,
        reversesId: plan.original.id, reason: why, total: plan.total, debitTotal: plan.total,
        creditTotal: plan.total, simulation: !!record.simulation, manual: false, lines: plan.lines,
      });
    });
    [...groups.values()].forEach((group, i) => {
      if (group.sequence <= (Number(counterSnaps[i]?.data()?.sequence) || 0)) return;
      tx.set(group.ref, { id: group.ref.id, journal: group.journal, fiscalYear: group.year,
        sequence: group.sequence, updatedAt: at }, { merge: true });
    });
    tx.update(recordRef, { state: 'REVERSED', reversalReason: why, reversedByUid: actorUid,
      reversedAt: at, updatedAt: at, history });
    return { reversed: true, alreadyReversed: false, mirrorEntryIds: plans.map(plan => plan.id) };
  });
}

module.exports = { reverseExpense, documentId };

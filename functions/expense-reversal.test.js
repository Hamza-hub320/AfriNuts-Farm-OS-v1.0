const test = require('node:test');
const assert = require('node:assert/strict');
const { documentId, reverseExpense } = require('./expense-reversal');

test('expense reversal journal IDs are stable UUIDs', () => {
  const first = documentId('121', 'EXPENSE_REVERSAL:expense-1');
  assert.match(first, /^[0-9a-f]{8}-[0-9a-f]{4}-3[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  assert.equal(documentId('121', 'EXPENSE_REVERSAL:expense-1'), first);
  assert.notEqual(documentId('121', 'EXPENSE_REVERSAL:expense-2'), first);
});

test('expense reversal requires a chief and a typed reason before opening a transaction', async () => {
  await assert.rejects(reverseExpense({ db: {}, farmId: '121', expenseId: 'x', actorUid: 'u', capacity: 'FARM_DIRECTOR', reason: 'typo' }), /Only a chief/);
  await assert.rejects(reverseExpense({ db: {}, farmId: '121', expenseId: 'x', actorUid: 'u', capacity: 'CEO', reason: ' ' }), /Enter a reason/);
});

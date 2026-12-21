import assert from 'node:assert/strict';
import test from 'node:test';
import { approvedReferences, lotKey } from '../integrations/portal/lib/dispatchEligibility.ts';

test('accepted offers require current assignment and approval audit', () => {
    const offer = {status:'ACCEPTED', buyerId:'buyer', batchIds:['LOT-CONV-8238A4']};
    const buyer = {companyName:'Buyer', allowedBatchIds:['AFN-COOP-CONV-261217-8238A4'],
        auditTrail:[{action:'pending_assign_approved',payload:{kind:'batch',mode:'add',items:['LOT-CONV-8238A4']}}]};
    assert.equal(lotKey(buyer.allowedBatchIds[0]), 'CONV-8238A4');
    assert.deepEqual(approvedReferences(offer,buyer), offer.batchIds);
    for (const status of ['DRAFT','REJECTED','CANCELLED','EXPORTED'])
        assert.deepEqual(approvedReferences({...offer,status},buyer), []);
    assert.deepEqual(approvedReferences(offer,{...buyer,allowedBatchIds:[]}), []);
    assert.deepEqual(approvedReferences(offer,{...buyer,auditTrail:[]}), []);
    assert.deepEqual(approvedReferences(offer,{...buyer,allowedBatchIds:['LOT-ORG-8238A4']}), []);
    assert.deepEqual(approvedReferences(offer,{...buyer,allowedBatchIds:['LOT-CONV-8238']}), []);
});

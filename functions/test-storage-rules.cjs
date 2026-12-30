// Run only against the local Firestore and Storage emulators.
const assert = require('node:assert/strict');
const storageHost = process.env.FIREBASE_STORAGE_EMULATOR_HOST || '127.0.0.1:9199';
const firestoreHost = process.env.FIRESTORE_EMULATOR_HOST;
if (!firestoreHost) throw Error('FIRESTORE_EMULATOR_HOST is required');
const project = 'demo-afrinuts-warehouse';
const bucket = 'afrinuts-farm-os.firebasestorage.app';
const firestoreBase = `http://${firestoreHost}/v1/projects/${project}/databases/(default)/documents/`;
const storageBase = `http://${storageHost}/v0/b/${bucket}/o`;
const enc = value => Buffer.from(JSON.stringify(value)).toString('base64url');
function auth(uid) {
    return `${enc({ alg: 'none', typ: 'JWT' })}.${enc({ aud: project, iss: `https://securetoken.google.com/${project}`,
        sub: uid, user_id: uid, iat: Math.floor(Date.now() / 1000), exp: Math.floor(Date.now() / 1000) + 3600,
        firebase: { sign_in_provider: 'custom', identities: {} } })}.`;
}
async function putUser(uid, data) {
    const fields = Object.fromEntries(Object.entries(data).map(([key, value]) => [key,
        typeof value === 'boolean' ? { booleanValue: value } : typeof value === 'number' ? { integerValue: String(value) } : { stringValue: value }]));
    return fetch(`${firestoreBase}users/${uid}`, { method: 'PATCH', headers: { Authorization: 'Bearer owner', 'Content-Type': 'application/json' },
        body: JSON.stringify({ fields }) });
}
async function upload(path, uid, bytes = Buffer.from('test'), contentType = 'image/jpeg') {
    return fetch(`${storageBase}?uploadType=media&name=${encodeURIComponent(path)}`, { method: 'POST',
        headers: { ...(uid ? { Authorization: `Bearer ${auth(uid)}` } : {}), 'Content-Type': contentType }, body: bytes });
}
async function getObject(path, uid) {
    return fetch(`${storageBase}/${encodeURIComponent(path)}`, {
        headers: uid ? { Authorization: `Bearer ${auth(uid)}` } : {},
    });
}
async function listObjects(prefix, uid) {
    return fetch(`${storageBase}?prefix=${encodeURIComponent(prefix)}`, {
        headers: uid ? { Authorization: `Bearer ${auth(uid)}` } : {},
    });
}
async function main() {
    for (const [uid, role, businessRoles] of [
        ['storage-ceo', 'CEO', ''], ['storage-cd', 'MANAGER', 'COMMERCIAL_DIRECTOR'],
        ['storage-manager', 'MANAGER', ''], ['storage-qc', 'QC_OFFICER', ''],
        ['storage-field', 'SUPERVISOR', 'FIELD_SUPERVISOR'], ['storage-ndc', 'SUPERVISOR', 'NDC_SUPERVISOR'],
        ['storage-compliance', 'MANAGER', 'COMPLIANCE_OFFICER'],
        ['storage-farm', 'MANAGER', 'FARM_DIRECTOR'], ['storage-ndc-manager', 'MANAGER', 'NDC_MANAGER'],
    ]) {
        assert.equal((await putUser(uid, { role, farmId: '1', businessRoles, isActive: true })).status, 200);
    }
    const seed = async (path, data) => fetch(`${firestoreBase}${path}`, { method: 'PATCH', headers: {
        Authorization: 'Bearer owner', 'Content-Type': 'application/json' },
        body: JSON.stringify({ fields: Object.fromEntries(Object.entries(data).map(([key, value]) => [key,
            typeof value === 'number' ? { integerValue: String(value) } : typeof value === 'boolean' ? { booleanValue: value } : { stringValue: value }])) }) });
    await seed('farms/1/expense_records/expense-own', { farmId: 1, recorderUid: 'storage-compliance', state: 'SUBMITTED', categoryKey: 'INSPECTION_CERTIFICATION' });
    await seed('farms/1/expense_records/expense-other', { farmId: 1, recorderUid: 'storage-farm', state: 'SUBMITTED', categoryKey: 'FARM_INPUTS' });
    await seed('farms/1/expense_records/expense-out-of-scope', { farmId: 1, recorderUid: 'storage-compliance', state: 'SUBMITTED', categoryKey: 'TRANSPORT_TO_BUYER' });
    await seed('farms/1/tasks/field-task', { farmId: 1, workArea: 'FIELD' });
    await seed('farms/1/tasks/ndc-task', { farmId: 1, workArea: 'NDC' });
    assert.equal((await upload('farms/1/documents/finance/test.pdf', 'storage-cd', Buffer.from('finance'), 'application/pdf')).status, 200,
        'Commercial Director can upload finance attachments');
    assert.equal((await upload('farms/1/documents/finance/denied.pdf', 'storage-manager', Buffer.from('finance'), 'application/pdf')).status, 403,
        'plain Manager cannot upload finance attachments');
    assert.equal((await upload('farms/1/expenses/1/photos/receipt.jpg', 'storage-cd')).status, 403,
        'Commercial Director cannot upload expense photos');
    assert.equal((await upload('farms/1/certification_documents/1/cert.pdf', 'storage-ceo', Buffer.from('cert'), 'application/pdf')).status, 200,
        'CEO can upload certification documents');
    assert.equal((await upload('farms/1/certification_documents/2/cert.pdf', 'storage-qc', Buffer.from('cert'), 'application/pdf')).status, 403,
        'QC cannot upload certification documents');
    assert.equal((await getObject('farms/1/certification_documents/1/cert.pdf', 'storage-qc')).status, 200,
        'QC can read certification documents');
    assert.equal((await upload('farms/1/expenses/1/photos/receipt.jpg', 'storage-ceo')).status, 200,
        'CEO can upload expense photos');
    const ownReceipt = 'farms/1/expense_attachments/expense-own/receipt.pdf';
    assert.equal((await upload(ownReceipt, 'storage-compliance', Buffer.from('own receipt'), 'application/pdf')).status, 200,
        'Recorder can upload an in-scope receipt for own SUBMITTED expense');
    assert.equal((await upload('farms/1/expense_attachments/expense-other/receipt.pdf', 'storage-compliance', Buffer.from('other'), 'application/pdf')).status, 403,
        'Recorder cannot upload another recorder receipt');
    assert.equal((await upload('farms/1/expense_attachments/expense-out-of-scope/receipt.pdf', 'storage-compliance', Buffer.from('out of scope'), 'application/pdf')).status, 403,
        'Recorder cannot upload out-of-scope category receipt');
    assert.equal((await getObject(ownReceipt, 'storage-ceo')).status, 200,
        'Chief can read expense receipt');
    assert.equal((await getObject(ownReceipt, 'storage-farm')).status, 403,
        'Other scoped recorder cannot read expense receipt');
    assert.equal((await getObject(ownReceipt)).status, 403,
        'Signed-out user cannot read expense receipt');
    assert.equal((await upload('farms/1/expense_attachments/expense-own/signed-out.pdf', null, Buffer.from('no auth'), 'application/pdf')).status, 403,
        'Signed-out user cannot upload expense receipt');
    assert.equal((await upload('farms/1/expense_attachments/expense-own/wrong.txt', 'storage-compliance', Buffer.from('wrong type'), 'text/plain')).status, 403,
        'Wrong receipt content type is denied');
    assert.equal((await upload('farms/1/expense_attachments/expense-own/oversize.pdf', 'storage-compliance', Buffer.alloc(25 * 1024 * 1024 + 1), 'application/pdf')).status, 403,
        'Expense receipt larger than 25 MB is denied');
    assert.equal((await fetch(`${storageBase}/${encodeURIComponent(ownReceipt)}`, { method: 'DELETE', headers: { Authorization: `Bearer ${auth('storage-compliance')}` } })).status, 403,
        'Expense receipt delete is denied');
    assert.equal((await listObjects('farms/1/expense_attachments/expense-own/', 'storage-compliance')).status, 403,
        'Expense receipt list is denied');
    assert.equal((await getObject('farms/1/expenses/1/photos/receipt.jpg', 'storage-cd')).status, 403,
        'Commercial Director cannot read expense photos');
    assert.equal((await upload('farms/1/tasks/field-task/photos/field.jpg', 'storage-field')).status, 200,
        'Field Supervisor can upload FIELD task photo');
    assert.equal((await upload('farms/1/tasks/ndc-task/photos/field-denied.jpg', 'storage-field')).status, 403,
        'Field Supervisor cannot upload NDC task photo');
    assert.equal((await upload('farms/1/tasks/ndc-task/photos/ndc.jpg', 'storage-ndc')).status, 200,
        'NDC Supervisor can upload NDC task photo');
    assert.equal((await upload('farms/1/photos/too-large.jpg', 'storage-ceo', Buffer.alloc(25 * 1024 * 1024 + 1))).status, 403,
        'uploads larger than 25 MB are denied');
    for (const path of ['farms/1/photos/test.jpg', 'farms/1/blocks/1/photos/test.jpg',
        'farms/1/tasks/field-task/photos/test.jpg', 'farms/1/expenses/1/photos/test.jpg',
        'farms/1/supplier_inspections/1/evidence/test.jpg', 'farms/1/supplier_disputes/1/evidence/test.jpg',
        'farms/1/certification_documents/1/test.pdf', 'farms/1/compliance_verifications/1/evidence/test.pdf',
        'farms/1/documents/finance/test.pdf', 'farms/1/documents/trace.txt']) {
        const response = await getObject(path);
        assert.equal(response.status, 403, `signed-out get denied for ${path}`);
    }
    console.log('Storage rules passed: expense_attachments cases (own/in-scope allow; other recorder, out-of-scope, signed-out, oversize, wrong type, delete, list deny; chief get allow), plus existing role-gated finance/cert/task/legacy-expense cases and signed-out reads across 10 path families');
}
main().catch(error => { console.error(error); process.exitCode = 1; });

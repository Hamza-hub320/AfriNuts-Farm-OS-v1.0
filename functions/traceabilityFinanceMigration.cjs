// Usage: node functions/traceabilityFinanceMigration.cjs [--backfill|--strip]
// Dry-run is the default. --backfill writes a local backup and copies private
// fields while leaving public documents intact. Deploy rules before --strip.
const admin = require('firebase-admin');
const fs = require('node:fs');
const path = require('node:path');

if (!admin.apps.length) admin.initializeApp({ credential: admin.credential.applicationDefault(), projectId: 'afrinuts-farm-os' });
const db = admin.firestore();
const backfill = process.argv.includes('--backfill');
const strip = process.argv.includes('--strip');
const moved = ['buyer', 'destination', 'pricePerKg', 'totalAmount', 'revenueId', 'receivedBy', 'shipmentName'];
const numeric = value => Number.isFinite(Number(value)) ? Number(value) : 0;
const hasMovedData = d => moved.some(k => d[k] != null && d[k] !== '')
    || numeric(d.pricePerKg) > 0 || numeric(d.totalAmount) > 0;
const country = destination => typeof destination === 'string' && destination.trim()
    ? destination.split(',').pop().trim() : null;

async function loadCollection(farmId, collection, kind) {
    const snap = await db.collection('farms').doc(farmId).collection(collection).get();
    return snap.docs.map(doc => ({
        ref: doc.ref, id: doc.id, kind, farmId, data: doc.data(),
        financeId: `${kind}-${doc.id}`,
    }));
}

async function main() {
    // Farm documents may be implicit parents (for example when the only
    // stored documents are in farms/{farmId}/subcollections). A normal
    // collection get() omits those parents, while listDocuments() returns
    // every collection document reference, including phantom parents.
    const farmRefs = await db.collection('farms').listDocuments();
    const rows = [];
    for (const farmRef of farmRefs) {
        rows.push(...await loadCollection(farmRef.id, 'batch_traceability', 'batch'));
        rows.push(...await loadCollection(farmRef.id, 'master_traceability', 'master'));
    }
    const candidates = rows.filter(row => hasMovedData(row.data));
    const sums = candidates.reduce((out, row) => {
        out.pricePerKg += numeric(row.data.pricePerKg);
        out.totalAmount += numeric(row.data.totalAmount);
        return out;
    }, { pricePerKg: 0, totalAmount: 0 });
    console.log(JSON.stringify({ mode: backfill ? 'backfill' : strip ? 'strip' : 'dry-run', farms: farmRefs.length,
        traceDocuments: rows.length, candidates: candidates.length,
        batch: candidates.filter(x => x.kind === 'batch').length,
        master: candidates.filter(x => x.kind === 'master').length, sums }, null, 2));
    if (!backfill && !strip) return;

    const backupPath = path.resolve(`traceability-finance-backup-${new Date().toISOString().replace(/[:.]/g, '-')}.json`);
    fs.writeFileSync(backupPath, JSON.stringify(candidates.map(row => ({
        farmId: row.farmId, kind: row.kind, id: row.id, data: row.data,
    })), null, 2), { flag: 'wx' });
    console.log(`Backup: ${backupPath}`);

    if (backfill) {
        for (let offset = 0; offset < candidates.length; offset += 400) {
            const batch = db.batch();
            for (const row of candidates.slice(offset, offset + 400)) {
                const d = row.data;
                const finance = { id: row.financeId, kind: row.kind, farmId: row.farmId, traceId: row.id,
                    batchNumber: d.batchNumber || null, masterBatchNumber: d.masterBatchNumber || null,
                    buyer: d.buyer || null, destination: d.destination || null,
                    pricePerKg: numeric(d.pricePerKg), totalAmount: numeric(d.totalAmount),
                    revenueId: d.revenueId || null, receivedBy: d.receivedBy || null,
                    shipmentName: d.shipmentName || null, updatedAt: admin.firestore.FieldValue.serverTimestamp(),
                    migratedAt: admin.firestore.FieldValue.serverTimestamp() };
                batch.set(db.collection('farms').doc(row.farmId).collection('traceability_finance').doc(row.financeId), finance, { merge: true });
                batch.update(row.ref, { destinationCountry: country(d.destination) });
            }
            await batch.commit();
        }
        console.log(JSON.stringify({ copied: candidates.length, stripped: 0, backup: backupPath }));
        return;
    }
    const sidecars = await Promise.all(candidates.map(row => db.collection('farms').doc(row.farmId)
        .collection('traceability_finance').doc(row.financeId).get()));
    const missingSidecars = sidecars.filter(doc => !doc.exists).length;
    if (missingSidecars) throw new Error(`Refusing to strip: ${missingSidecars} trace documents have no finance sidecar`);
    for (let offset = 0; offset < candidates.length; offset += 400) {
        const batch = db.batch();
        for (const row of candidates.slice(offset, offset + 400)) {
            batch.update(row.ref, Object.fromEntries(moved.map(key => [key, admin.firestore.FieldValue.delete()])));
        }
        await batch.commit();
    }
    console.log(JSON.stringify({ copied: candidates.length, stripped: candidates.length, backup: backupPath }));
}

main().catch(error => { console.error(error); process.exitCode = 1; });

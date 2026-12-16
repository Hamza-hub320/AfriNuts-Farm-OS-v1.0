// Deploy to the buyer portal as netlify/functions/warehouseDispatch.ts.
import type { Handler } from '@netlify/functions';
import { initializeApp, cert, getApps } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';

if (!getApps().length) initializeApp({ credential: cert({
    projectId: process.env.FIREBASE_PROJECT_ID,
    clientEmail: process.env.FIREBASE_CLIENT_EMAIL,
    privateKey: process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, '\n'),
}) });
const db = getFirestore();
const roles = new Set(['OWNER','CEO','MANAGER','SUPERVISOR','OPERATOR','FORKLIFT_OPERATOR']);
const reply = (statusCode: number, body: unknown) => ({
    statusCode, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' }, body: JSON.stringify(body),
});

// Return only the warehouse projection, never prices, contacts or full buyer records.
export const handler: Handler = async event => {
    if (event.httpMethod !== 'POST') return reply(405, { error: 'method_not_allowed' });
    const auth = event.headers.authorization || event.headers.Authorization;
    if (!auth?.startsWith('Bearer ')) return reply(401, { error: 'unauthenticated' });
    let uid: string;
    try { uid = (await getAuth().verifyIdToken(auth.slice(7))).uid; }
    catch { return reply(401, { error: 'unauthenticated' }); }
    try {
        const farmId = String(JSON.parse(event.body || '{}').farmId || '');
        if (!/^\d+$/.test(farmId)) return reply(400, { error: 'invalid_farm' });
        const user = (await db.collection('users').doc(uid).get()).data();
        if (!user || user.isActive === false || !roles.has(user.role) || String(user.farmId ?? '') !== farmId)
            return reply(403, { error: 'not_authorized' });
        const farm = db.collection('farms').doc(farmId);
        const offers = await farm.collection('sale_offers').where('status', '==', 'ACCEPTED').get();
        const buyers = new Map<string, any>();
        const dispatches: object[] = [];
        for (const doc of offers.docs) {
            const offer = doc.data();
            if (!offer.buyerId || !Array.isArray(offer.batchIds)) continue;
            if (!buyers.has(offer.buyerId))
                buyers.set(offer.buyerId, (await farm.collection('buyers').doc(offer.buyerId).get()).data());
            const buyer = buyers.get(offer.buyerId);
            if (!buyer?.companyName || !Array.isArray(buyer.allowedBatchIds) || !Array.isArray(buyer.auditTrail)) continue;
            const allowed = new Set(buyer.allowedBatchIds.map(String));
            const approved = new Set<string>();
            for (const entry of buyer.auditTrail) {
                const p = entry?.payload;
                if (entry?.action === 'pending_assign_approved' && p?.kind === 'batch'
                    && p.mode !== 'remove' && Array.isArray(p.items))
                    for (const id of p.items.map(String)) if (allowed.has(id)) approved.add(id);
            }
            for (const id of offer.batchIds.map(String)) if (approved.has(id)) dispatches.push({
                batchId: id, buyerId: offer.buyerId, buyerName: buyer.companyName,
                offerReference: offer.offerNumber || offer.offerId || doc.id,
            });
        }
        return reply(200, { dispatches });
    } catch { return reply(500, { error: 'lookup_failed' }); }
};

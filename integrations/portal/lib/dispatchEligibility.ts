/** Normalize only documented complete lot references. */
export function lotKey(value: unknown): string {
    const s = String(value ?? '').trim().toUpperCase();
    const parts = s.split('-');
    if (parts.length === 5 && parts[0] === 'AFN' && ['ORG', 'CONV'].includes(parts[2])
        && /^[0-9A-F]{6}$/.test(parts[4])) return parts[2] + '-' + parts[4];
    return s.replace(/^LOT-/, '');
}

export function approvedReferences(offer: any, buyer: any): string[] {
    if (offer?.status !== 'ACCEPTED' || !offer.buyerId || !Array.isArray(offer.batchIds)
        || !buyer?.companyName || !Array.isArray(buyer.allowedBatchIds) || !Array.isArray(buyer.auditTrail)) return [];
    const allowed = new Set(buyer.allowedBatchIds.map(lotKey).filter(Boolean));
    const approved = new Set<string>();
    for (const entry of buyer.auditTrail) {
        const p = entry?.payload;
        if (entry?.action === 'pending_assign_approved' && p?.kind === 'batch'
            && p.mode !== 'remove' && Array.isArray(p.items))
            for (const id of p.items) {
                const key = lotKey(id);
                if (allowed.has(key)) approved.add(key);
            }
    }
    return offer.batchIds.map(String).filter((id: string) => approved.has(lotKey(id)));
}

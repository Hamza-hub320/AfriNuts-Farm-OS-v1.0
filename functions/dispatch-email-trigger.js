/** A shipment email is eligible only for a confirmed outbound dispatch move. */
function isConfirmedDispatch(m) {
  return !!m && typeof m.fromCode === 'string' && m.fromCode.startsWith('DSP-')
    && !m.toCode && typeof m.reason === 'string'
    && (m.reason === 'Dispatch → out' || m.reason.startsWith('Dispatch → out · '));
}
module.exports = {isConfirmedDispatch};

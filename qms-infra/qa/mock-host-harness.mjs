import crypto from 'node:crypto';

/**
 * Mock HMIS (Appointments + Signed Webhook Receiver) and Mock Banking/Retail
 * Headless Host Integration Harness (AC-09, DEC-03, INT-WH-001..004).
 * Matches exact backend headers (`X-QMS-Timestamp`, `X-QMS-Signature: v1=<hex>`)
 * and strict Jackson DTO contracts (zero unknown JSON properties).
 */
export function signQmsWebhook(secret, timestampEpochSec, payloadJson) {
  const mac = crypto
    .createHmac('sha256', secret)
    .update(`${timestampEpochSec}.${payloadJson}`)
    .digest('hex');
  return {
    timestampHeader: String(timestampEpochSec),
    signatureHeader: `v1=${mac}`,
  };
}

export function verifyQmsWebhook({
  secret,
  timestampHeader,
  signatureHeader,
  payloadJson,
  nowEpochSec = Math.floor(Date.now() / 1000),
  maxDriftSec = 300,
}) {
  if (!signatureHeader || !signatureHeader.startsWith('v1=')) {
    return { valid: false, reason: 'MALFORMED_SIGNATURE' };
  }
  const ts = Number(timestampHeader);
  if (!Number.isFinite(ts) || Math.abs(nowEpochSec - ts) > maxDriftSec) {
    return { valid: false, reason: 'REPLAY_WINDOW_EXCEEDED' };
  }
  const expected = crypto
    .createHmac('sha256', secret)
    .update(`${ts}.${payloadJson}`)
    .digest('hex');
  const provided = signatureHeader.slice(3);
  if (
    expected.length !== provided.length ||
    !crypto.timingSafeEqual(Buffer.from(expected), Buffer.from(provided))
  ) {
    return { valid: false, reason: 'SIGNATURE_MISMATCH' };
  }
  return { valid: true, reason: 'VERIFIED' };
}

/** Matches AppointmentController.CheckInAppointmentRequest strictly (`{ externalRef }`). */
export function buildMockHmisAppointmentCheckIn(siteId, bookingRef) {
  return {
    method: 'POST',
    path: `/api/v1/sites/${siteId}/appointments/checkin`,
    body: {
      externalRef: bookingRef,
    },
  };
}

/** Matches OperatorQueueController.CallNextRequest + X-Acted-By-User proxy header strictly. */
export function buildMockBankingHeadlessCallNext(tellerId, servicePointId, overrideLanguage = 'hi') {
  return {
    method: 'POST',
    path: `/api/v1/service-points/${servicePointId}/call-next`,
    headers: {
      'X-Acted-By-User': tellerId,
    },
    body: {
      completeCurrent: true,
      overrideLanguage,
    },
  };
}

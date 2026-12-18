import assert from 'node:assert/strict';
import test from 'node:test';
import {
  buildMockBankingHeadlessCallNext,
  buildMockHmisAppointmentCheckIn,
  signQmsWebhook,
  verifyQmsWebhook,
} from './mock-host-harness.mjs';

test('AC-09 Mock HMIS webhook verifier matches backend X-QMS-Timestamp + X-QMS-Signature headers and blocks replay > 5 min or tampering', () => {
  const secret = 'hmis-shared-webhook-secret';
  const payload = JSON.stringify({ eventType: 'TOKEN_CALLED', tokenNumber: 'G-042' });
  const now = 1_766_000_000;

  const { timestampHeader, signatureHeader } = signQmsWebhook(secret, now, payload);
  assert.equal(signatureHeader.startsWith('v1='), true);
  assert.equal(
    verifyQmsWebhook({ secret, timestampHeader, signatureHeader, payloadJson: payload, nowEpochSec: now + 60 }).valid,
    true
  );

  // Replay older than 5 min (301s) rejected (AC-15)
  const replayed = verifyQmsWebhook({ secret, timestampHeader, signatureHeader, payloadJson: payload, nowEpochSec: now + 301 });
  assert.equal(replayed.valid, false);
  assert.equal(replayed.reason, 'REPLAY_WINDOW_EXCEEDED');

  // Tampered body rejected
  const tampered = verifyQmsWebhook({ secret, timestampHeader, signatureHeader, payloadJson: payload + ' ', nowEpochSec: now });
  assert.equal(tampered.valid, false);
  assert.equal(tampered.reason, 'SIGNATURE_MISMATCH');
});

test('AC-09 Mock HMIS appointment check-in and Banking headless proxy payloads match strict backend DTO contracts', () => {
  const hmis = buildMockHmisAppointmentCheckIn('00000000-0000-0000-0000-000000000001', 'OPD-2026-9912');
  assert.equal(hmis.path, '/api/v1/sites/00000000-0000-0000-0000-000000000001/appointments/checkin');
  assert.deepEqual(Object.keys(hmis.body), ['externalRef']);
  assert.equal(hmis.body.externalRef, 'OPD-2026-9912');

  const bank = buildMockBankingHeadlessCallNext('teller.sharma', '00000000-0000-0000-0000-000000000009', 'hi');
  assert.equal(bank.path, '/api/v1/service-points/00000000-0000-0000-0000-000000000009/call-next');
  assert.equal(bank.headers['X-Acted-By-User'], 'teller.sharma');
  assert.deepEqual(Object.keys(bank.body).sort(), ['completeCurrent', 'overrideLanguage']);
  assert.equal(bank.body.overrideLanguage, 'hi');
});

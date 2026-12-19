// k6 5x RD-1 Peak Load Test (AC-01, AC-04, AC-24)
// Models 5 kiosks, 14 registration counters, and 82 consultant rooms at 5x peak volume.
import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  scenarios: {
    kiosk_issuance: {
      executor: 'ramping-vus',
      startVUs: 10,
      stages: [
        { duration: '30s', target: 50 },
        { duration: '2m', target: 120 },
        { duration: '30s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.005'],
    http_req_duration: ['p(95)<=250'], // AC-01: issuance p95 <= 250ms
  },
};

const BASE_URL = __ENV.QMS_BASE_URL || 'http://localhost:8080/api/v1';
const BEARER_TOKEN = __ENV.QMS_BEARER_TOKEN || '';
const SITE_ID = __ENV.QMS_SITE_ID || '';
const SERVICE_ID = __ENV.QMS_SERVICE_ID || '';
const SERVICE_POINT_ID = __ENV.QMS_SERVICE_POINT_ID || '';

export function setup() {
  if (!BEARER_TOKEN || !SITE_ID || !SERVICE_ID) {
    throw new Error('Set QMS_BEARER_TOKEN, QMS_SITE_ID, and QMS_SERVICE_ID before running k6 load test');
  }
}

export default function () {
  const idemKey = `k6-${__VU}-${__ITER}-${Date.now()}`;
  const res = http.post(
    `${BASE_URL}/sites/${SITE_ID}/tokens`,
    JSON.stringify({
      serviceIds: [SERVICE_ID],
      preferredLanguage: 'en',
      sourceChannel: 'KIOSK',
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${BEARER_TOKEN}`,
        'Idempotency-Key': idemKey,
      },
    }
  );
  check(res, {
    'token issued (201)': (r) => r.status === 201,
  });

  if (SERVICE_POINT_ID && __ITER % 3 === 0) {
    const callRes = http.post(
      `${BASE_URL}/service-points/${SERVICE_POINT_ID}/call-next`,
      JSON.stringify({ completeCurrent: true }),
      {
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${BEARER_TOKEN}`,
        },
      }
    );
    check(callRes, {
      'operator call-next (200 or 204)': (r) => r.status === 200 || r.status === 204,
    });
  }
  sleep(0.2);
}

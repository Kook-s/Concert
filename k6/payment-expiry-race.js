import http from 'k6/http';
import { sleep } from 'k6';
import { Counter } from 'k6/metrics';

// 결제 제한 시간이 끝나는 순간에 결제와 만료 스케줄러를 겹치게 한다.
// k6/run-payment-expiry-race.sh 가 만료 시각(EXPIRE_AT_MS)에 맞춘 예약을 먼저 넣는다.
const paid = new Counter('race_payment_success');
const rejected = new Counter('race_payment_rejected');
const unexpected = new Counter('race_payment_unexpected');

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const USERS = Number(__ENV.USERS || 100);
const EXPIRE_AT_MS = Number(__ENV.EXPIRE_AT_MS);
const LEAD_MS = Number(__ENV.LEAD_MS || 150);
const JSON_HEADERS = { 'Content-Type': 'application/json' };

export const options = {
  scenarios: {
    race: { executor: 'per-vu-iterations', vus: USERS, iterations: 1, maxDuration: '90s' },
  },
  thresholds: { race_payment_unexpected: ['count==0'] },
};

export function setup() {
  const tokens = [];
  for (let userId = 1; userId <= USERS; userId += 1) {
    const res = http.post(`${BASE_URL}/api/v1/queue/tokens`, JSON.stringify({ userId }), { headers: JSON_HEADERS });
    if (res.status !== 201 || res.json('status') !== 'ACTIVE') {
      throw new Error(`token setup failed: ${res.status} ${res.body}`);
    }
    tokens.push(res.json('token'));
  }
  return { tokens };
}

export default function (data) {
  const userId = __VU;
  // 만료 직전 LEAD_MS 구간에 결제를 고르게 흩어 보낸다.
  const sendAt = EXPIRE_AT_MS - LEAD_MS * (1 - (userId - 1) / USERS);
  const wait = sendAt - Date.now();
  if (wait > 0) sleep(wait / 1000);

  const res = http.post(
    `${BASE_URL}/api/v1/payments`,
    JSON.stringify({ userId, reservationId: userId }),
    { headers: { ...JSON_HEADERS, Token: data.tokens[userId - 1] } },
  );
  let body = null;
  try { body = res.json(); } catch (_) { /* unexpected 로 집계 */ }

  if (res.status === 200 && body && body.paymentId) paid.add(1);
  else if (body && body.errorCode === 'BUSINESS_ERROR') rejected.add(1);
  else { unexpected.add(1); console.error(`${res.status} ${res.body}`); }
}

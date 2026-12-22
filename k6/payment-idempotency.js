import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';

const paymentSuccess = new Counter('payment_success');
const alreadyPaid = new Counter('payment_already_paid');
const lockTimeout = new Counter('payment_lock_timeout');
const unexpectedResponses = new Counter('payment_unexpected_responses');
const serverErrorRate = new Rate('payment_server_error_rate');
const paymentDuration = new Trend('payment_contention_duration', true);

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const REQUESTS = Number(__ENV.REQUESTS || 50);
const USER_ID = Number(__ENV.USER_ID || 1);
const CHARGE_AMOUNT = Number(__ENV.CHARGE_AMOUNT || 200000);

export const options = {
  scenarios: {
    duplicate_payment: {
      executor: 'per-vu-iterations',
      vus: REQUESTS,
      iterations: 1,
      maxDuration: '30s',
    },
  },
  thresholds: {
    payment_success: ['count==1'],
    payment_already_paid: [`count==${REQUESTS - 1}`],
    payment_lock_timeout: ['count==0'],
    payment_unexpected_responses: ['count==0'],
    payment_server_error_rate: ['rate==0'],
    payment_contention_duration: ['p(95)<5000'],
  },
};

function issueActiveToken() {
  const response = http.post(
    `${BASE_URL}/api/v1/queue/tokens`,
    JSON.stringify({ userId: USER_ID }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'setup token' } },
  );
  const body = response.json();
  if (response.status !== 201 || body.status !== 'ACTIVE') {
    throw new Error(`Token setup failed: status=${response.status}, body=${response.body}`);
  }
  return body.token;
}

export function setup() {
  const tokens = [];
  for (let i = 0; i < REQUESTS; i += 1) {
    tokens.push(issueActiveToken());
  }

  const charge = http.post(
    `${BASE_URL}/api/v1/users/${USER_ID}/point`,
    JSON.stringify({ amount: CHARGE_AMOUNT }),
    {
      headers: { 'Content-Type': 'application/json', Token: tokens[0] },
      tags: { name: 'setup point charge' },
    },
  );
  if (charge.status !== 200 || charge.json('currentAmount') !== CHARGE_AMOUNT) {
    throw new Error(`Point setup failed: status=${charge.status}, body=${charge.body}`);
  }

  const reservation = http.post(
    `${BASE_URL}/api/v1/reservations`,
    JSON.stringify({ userId: USER_ID, concertId: 1, scheduleId: 1, seatId: 1 }),
    {
      headers: { 'Content-Type': 'application/json', Token: tokens[0] },
      tags: { name: 'setup reservation' },
    },
  );
  const reservationId = reservation.json('reservationId');
  if (reservation.status !== 200 || !reservationId) {
    throw new Error(`Reservation setup failed: status=${reservation.status}, body=${reservation.body}`);
  }

  return { tokens, reservationId };
}

export default function (data) {
  const token = data.tokens[__VU - 1];
  const response = http.post(
    `${BASE_URL}/api/v1/payments`,
    JSON.stringify({ userId: USER_ID, reservationId: data.reservationId }),
    {
      headers: { 'Content-Type': 'application/json', Token: token },
      tags: { name: 'POST /api/v1/payments duplicate' },
    },
  );

  let body;
  try {
    body = response.json();
  } catch (_) {
    body = null;
  }

  serverErrorRate.add(response.status >= 500);
  paymentDuration.add(response.timings.duration);

  if (response.status === 200 && body && body.paymentId) {
    paymentSuccess.add(1);
  } else if (response.status === 200 && body && body.message === '해당 예약건은 이미 결제되었습니다.') {
    alreadyPaid.add(1);
  } else if (body && String(body.payload || '').includes('락 획득 실패')) {
    lockTimeout.add(1);
  } else {
    unexpectedResponses.add(1);
  }
}

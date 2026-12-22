import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';

const chargeSuccess = new Counter('point_charge_success');
const unexpectedResponses = new Counter('point_charge_unexpected_responses');
const serverErrorRate = new Rate('point_charge_server_error_rate');
const chargeDuration = new Trend('point_charge_contention_duration', true);

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const REQUESTS = Number(__ENV.REQUESTS || 100);
const USER_ID = Number(__ENV.USER_ID || 1);
const AMOUNT = Number(__ENV.AMOUNT || 100);

export const options = {
  scenarios: {
    same_user_charge: {
      executor: 'per-vu-iterations',
      vus: REQUESTS,
      iterations: 1,
      maxDuration: '30s',
    },
  },
  thresholds: {
    point_charge_success: [`count==${REQUESTS}`],
    point_charge_unexpected_responses: ['count==0'],
    point_charge_server_error_rate: ['rate==0'],
    point_charge_contention_duration: ['p(95)<5000'],
  },
};

export function setup() {
  const response = http.post(
    `${BASE_URL}/api/v1/queue/tokens`,
    JSON.stringify({ userId: USER_ID }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'setup token' } },
  );
  const body = response.json();
  if (response.status !== 201 || body.status !== 'ACTIVE') {
    throw new Error(`Token setup failed: status=${response.status}, body=${response.body}`);
  }
  return { token: body.token };
}

export default function (data) {
  const response = http.post(
    `${BASE_URL}/api/v1/users/${USER_ID}/point`,
    JSON.stringify({ amount: AMOUNT }),
    {
      headers: { 'Content-Type': 'application/json', Token: data.token },
      tags: { name: 'POST /api/v1/users/:id/point concurrent' },
    },
  );

  let body;
  try {
    body = response.json();
  } catch (_) {
    body = null;
  }

  serverErrorRate.add(response.status >= 500);
  chargeDuration.add(response.timings.duration);

  if (response.status === 200 && body && Number.isFinite(body.currentAmount)) {
    chargeSuccess.add(1);
  } else {
    unexpectedResponses.add(1);
  }
}

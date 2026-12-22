import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';
import { sleep } from 'k6';

const recoveredSeats = new Counter('expiry_recovered_seats');
const unexpectedResponses = new Counter('expiry_unexpected_responses');
const recoveryDuration = new Trend('expiry_recovery_duration', true);

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const EXPECTED_SEATS = Number(__ENV.EXPECTED_SEATS || 50);
const MAX_WAIT_SECONDS = Number(__ENV.MAX_WAIT_SECONDS || 70);

export const options = {
  scenarios: {
    wait_for_recovery: {
      executor: 'shared-iterations',
      vus: 1,
      iterations: 1,
      maxDuration: `${MAX_WAIT_SECONDS + 5}s`,
    },
  },
  thresholds: {
    expiry_recovered_seats: [`count==${EXPECTED_SEATS}`],
    expiry_unexpected_responses: ['count==0'],
    expiry_recovery_duration: [`max<${MAX_WAIT_SECONDS * 1000}`],
  },
};

export function setup() {
  const response = http.post(
    `${BASE_URL}/api/v1/queue/tokens`,
    JSON.stringify({ userId: 1 }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'setup token' } },
  );
  const body = response.json();
  if (response.status !== 201 || body.status !== 'ACTIVE') {
    throw new Error(`Token setup failed: status=${response.status}, body=${response.body}`);
  }
  return { token: body.token, startedAt: Date.now() };
}

export default function (data) {
  while (Date.now() - data.startedAt < MAX_WAIT_SECONDS * 1000) {
    const response = http.get(
      `${BASE_URL}/api/v1/concerts/1/schedules/1/seats`,
      { headers: { Token: data.token }, tags: { name: 'GET available seats until recovered' } },
    );

    let body;
    try {
      body = response.json();
    } catch (_) {
      body = null;
    }

    if (response.status !== 200 || !body || !Array.isArray(body.seats)) {
      unexpectedResponses.add(1);
      return;
    }

    if (body.seats.length === EXPECTED_SEATS) {
      recoveredSeats.add(body.seats.length);
      recoveryDuration.add(Date.now() - data.startedAt);
      return;
    }

    if (body.seats.length !== 0) {
      unexpectedResponses.add(1);
      return;
    }

    sleep(1);
  }

  unexpectedResponses.add(1);
}

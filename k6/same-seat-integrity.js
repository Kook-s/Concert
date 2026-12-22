import http from 'k6/http';
import { Counter, Rate, Trend } from 'k6/metrics';

const reservationSuccess = new Counter('reservation_success');
const contentionRejected = new Counter('reservation_contention_rejected');
const lockTimeout = new Counter('reservation_lock_timeout');
const unexpectedResponses = new Counter('reservation_unexpected_responses');
const serverErrorRate = new Rate('reservation_server_error_rate');
const contentionDuration = new Trend('reservation_contention_duration', true);

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const USERS = Number(__ENV.USERS || 50);

export const options = {
  scenarios: {
    same_seat_contention: {
      executor: 'per-vu-iterations',
      vus: USERS,
      iterations: 1,
      maxDuration: '30s',
    },
  },
  thresholds: {
    reservation_success: ['count==1'],
    reservation_contention_rejected: [`count==${USERS - 1}`],
    reservation_lock_timeout: ['count==0'],
    reservation_unexpected_responses: ['count==0'],
    reservation_server_error_rate: ['rate==0'],
    reservation_contention_duration: ['p(95)<1000'],
  },
};

export function setup() {
  const tokens = [];

  for (let userId = 1; userId <= USERS; userId += 1) {
    const response = http.post(
      `${BASE_URL}/api/v1/queue/tokens`,
      JSON.stringify({ userId }),
      { headers: { 'Content-Type': 'application/json' }, tags: { name: 'setup token' } },
    );
    const body = response.json();
    if (response.status !== 201 || body.status !== 'ACTIVE') {
      throw new Error(`Active token setup failed: userId=${userId}, status=${response.status}, body=${response.body}`);
    }
    tokens.push(body.token);
  }

  return { tokens };
}

export default function (data) {
  const userId = __VU;
  const response = http.post(
    `${BASE_URL}/api/v1/reservations`,
    JSON.stringify({ userId, concertId: 1, scheduleId: 1, seatId: 1 }),
    {
      headers: { 'Content-Type': 'application/json', Token: data.tokens[userId - 1] },
      tags: { name: 'POST /api/v1/reservations same seat' },
    },
  );

  let body;
  try {
    body = response.json();
  } catch (_) {
    body = null;
  }

  serverErrorRate.add(response.status >= 500);
  contentionDuration.add(response.timings.duration);

  if (response.status === 200 && body && body.reservationId) {
    reservationSuccess.add(1);
    return;
  }

  const payload = String((body && body.payload) || '');
  if (body && body.errorCode === 'BUSINESS_ERROR' && payload.includes('UNAVAILABLE')) {
    contentionRejected.add(1);
  } else if (payload.includes('락 획득 실패')) {
    lockTimeout.add(1);
  } else {
    unexpectedResponses.add(1);
  }
}

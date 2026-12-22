import http from 'k6/http';
import { Counter } from 'k6/metrics';

const rejectedCrossUserRequests = new Counter('token_owner_rejected_requests');
const allowedOwnerRequests = new Counter('token_owner_allowed_requests');
const unexpectedResponses = new Counter('token_owner_unexpected_responses');

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: {
    token_owner_rejected_requests: ['count==2'],
    token_owner_allowed_requests: ['count==1'],
    token_owner_unexpected_responses: ['count==0'],
  },
};

export function setup() {
  const response = http.post(
    `${BASE_URL}/api/v1/queue/tokens`,
    JSON.stringify({ userId: 1 }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'setup token owner' } },
  );
  const body = response.json();
  if (response.status !== 201 || body.status !== 'ACTIVE') {
    throw new Error(`Token setup failed: status=${response.status}, body=${response.body}`);
  }
  return { token: body.token };
}

function assertRejected(response) {
  let body;
  try {
    body = response.json();
  } catch (_) {
    body = null;
  }
  if (response.status === 401 && body && body.errorCode === 'TOKEN_ERROR') {
    rejectedCrossUserRequests.add(1);
  } else {
    unexpectedResponses.add(1);
  }
}

export default function (data) {
  assertRejected(http.get(
    `${BASE_URL}/api/v1/users/2/point`,
    { headers: { Token: data.token }, tags: { name: 'cross-user point read' } },
  ));

  assertRejected(http.get(
    `${BASE_URL}/api/v1/queue/status`,
    {
      headers: { Token: data.token, 'User-Id': '2' },
      tags: { name: 'cross-user queue status' },
    },
  ));

  const ownerResponse = http.get(
    `${BASE_URL}/api/v1/users/1/point`,
    { headers: { Token: data.token }, tags: { name: 'owner point read' } },
  );
  if (ownerResponse.status === 200 && ownerResponse.json().userId === 1) {
    allowedOwnerRequests.add(1);
  } else {
    unexpectedResponses.add(1);
  }
}

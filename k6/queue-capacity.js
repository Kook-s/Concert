import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const activeTokens = new Counter('queue_active_tokens');
const waitingTokens = new Counter('queue_waiting_tokens');
const unexpectedResponses = new Counter('queue_unexpected_responses');
const issueFailures = new Rate('queue_issue_failure_rate');
const waitingRank = new Trend('queue_waiting_rank');

const BASE_URL = __ENV.BASE_URL || 'http://127.0.0.1:18080';
const REQUESTS = Number(__ENV.REQUESTS || 300);
const VUS = Number(__ENV.VUS || 100);

export const options = {
  scenarios: {
    concurrent_admission: {
      executor: 'shared-iterations',
      vus: VUS,
      iterations: REQUESTS,
      maxDuration: '30s',
    },
  },
  thresholds: {
    queue_active_tokens: ['count==200'],
    queue_waiting_tokens: [`count==${REQUESTS - 200}`],
    queue_unexpected_responses: ['count==0'],
    queue_issue_failure_rate: ['rate==0'],
  },
};

export default function () {
  const iteration = exec.scenario.iterationInTest;
  const userId = 101 + iteration;
  const response = http.post(
    `${BASE_URL}/api/v1/queue/tokens`,
    JSON.stringify({ userId }),
    {
      headers: { 'Content-Type': 'application/json' },
      tags: { name: 'POST /api/v1/queue/tokens' },
    },
  );

  let body;
  try {
    body = response.json();
  } catch (_) {
    body = null;
  }

  const issued = response.status === 201 && body && body.token;
  issueFailures.add(!issued);

  if (!issued) {
    unexpectedResponses.add(1);
    return;
  }

  if (body.status === 'ACTIVE') {
    activeTokens.add(1);
  } else if (body.status === 'WAITING') {
    waitingTokens.add(1);
    waitingRank.add(body.rank);
  } else {
    unexpectedResponses.add(1);
  }
}

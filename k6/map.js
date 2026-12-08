// SLO2 and SLO3 (Product Specification 4.2, QA Manual 5.4): 100 users load the terminals with their availability,
// as the map does, for a ramp-up of 1 minute and a hold of 3 minutes.
//
//   K6_PASSWORD=... k6 run -e BASE_URL=http://localhost:8080 k6/map.js
import http from 'k6/http';
import { check, sleep } from 'k6';
import { BASE_URL, HOLD, RAMP, authHeaders, endUserToken } from './lib.js';

const USERS = 100;

export const options = {
  setupTimeout: '5m',
  scenarios: {
    map: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: RAMP, target: USERS },
        { duration: HOLD, target: USERS },
      ],
      gracefulRampDown: '10s',
    },
  },
  thresholds: {
    'http_req_duration{name:terminals}': ['p(95)<300'], // SLO2
    http_req_failed: ['rate<0.01'], // SLO3: 5xx and network errors only (lib.js)
    checks: ['rate>0.99'],
  },
};

export function setup() {
  const tokens = [];
  for (let n = 1; n <= USERS; n++) {
    tokens.push(endUserToken('map', n));
  }
  return { tokens };
}

export default function (data) {
  const res = http.get(`${BASE_URL}/api/terminals`,
    { ...authHeaders(data.tokens[(__VU - 1) % USERS]), tags: { name: 'terminals' } });
  check(res, { 'terminals: 200 with a list': (r) => r.status === 200 && Array.isArray(r.json()) });
  // A user looks at the map for a moment before reloading it.
  sleep(1);
}

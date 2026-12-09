// Shared helpers of the k6 load tests (SCRUM-25, QA Manual 5.4).
import http from 'k6/http';
import { fail } from 'k6';

/** The application under test: the deployed one on the VM, or a local one. */
export const BASE_URL = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');

/**
 * Password of the synthetic load-test accounts. It comes from the environment, never from the repository (QA Manual
 * 3.4); the load workflow passes the DEMO_PASSWORD secret.
 */
const PASSWORD = __ENV.K6_PASSWORD;

/** Ramp-up and hold of every run (Product Specification 4.2): 1 minute and 3 minutes unless overridden. */
export const RAMP = __ENV.RAMP || '1m';
export const HOLD = __ENV.HOLD || '3m';

/**
 * SLO3 counts server errors: a 4xx is an answer of the business rules (a bike already reserved is 409), not a failure
 * of the service, so only 5xx and network errors make http_req_failed.
 */
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }));

const JSON_HEADERS = { 'Content-Type': 'application/json' };

export function authHeaders(token) {
  return { headers: { ...JSON_HEADERS, Authorization: `Bearer ${token}` } };
}

/**
 * The token of the synthetic end user {@code k6-<prefix>-<n>@uvs.example}: logged in when the account exists from an
 * earlier run, registered otherwise, so repeated runs do not keep creating accounts.
 */
export function endUserToken(prefix, n) {
  if (!PASSWORD || PASSWORD.length < 8) {
    fail('set K6_PASSWORD (at least 8 characters) for the load-test accounts');
  }
  const email = `k6-${prefix}-${n}@uvs.example`;
  const credentials = JSON.stringify({ email, password: PASSWORD });
  let res = http.post(`${BASE_URL}/api/auth/login`, credentials, { headers: JSON_HEADERS, tags: { name: 'login' } });
  if (res.status !== 200) {
    res = http.post(`${BASE_URL}/api/auth/register`,
      JSON.stringify({ email, password: PASSWORD, fullName: `Load test ${prefix} ${n}` }),
      { headers: JSON_HEADERS, tags: { name: 'register' } });
  }
  if (res.status !== 200 && res.status !== 201) {
    fail(`could not sign in ${email}: ${res.status} ${res.body}`);
  }
  return res.json('token');
}

/** The ids of the bikes that an end user can take now (BR-04), over every active terminal. */
export function availableBikes(token) {
  const terminals = http.get(`${BASE_URL}/api/terminals`, { ...authHeaders(token), tags: { name: 'setup' } }).json();
  const bikes = [];
  for (const terminal of terminals) {
    const details = http.get(`${BASE_URL}/api/terminals/${terminal.id}`,
      { ...authHeaders(token), tags: { name: 'setup' } }).json();
    for (const bike of details.bikes) {
      if (bike.offer === 'AVAILABLE') {
        bikes.push(bike.id);
      }
    }
  }
  return bikes;
}

/** A period of {@code minutes} that starts {@code aheadMinutes} from now, on a whole minute (BR-06). */
export function period(aheadMinutes, minutes) {
  const start = new Date(Date.now() + aheadMinutes * 60_000);
  start.setUTCSeconds(0, 0);
  const end = new Date(start.getTime() + minutes * 60_000);
  return { start: start.toISOString(), end: end.toISOString() };
}

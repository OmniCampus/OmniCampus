// SLO1, SLO3 and SLO4 (Product Specification 4.2, QA Manual 5.4).
//
//  - one_bike: 50 users reserve the same bike for the same period at the same moment; exactly one may get it (BR-08).
//  - reserve:  50 users reserve bikes for a ramp-up of 1 minute and a hold of 3 minutes; each reservation that is
//              made is cancelled at once, so the user may reserve again (BR-07) and the fleet stays free.
//
//   K6_PASSWORD=... k6 run -e BASE_URL=http://localhost:8080 k6/reserve.js
import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';
import { BASE_URL, HOLD, RAMP, authHeaders, availableBikes, endUserToken, period } from './lib.js';

const USERS = 50;

/** SLO4: reservations of the contested bike beyond the first. */
const doubleReservations = new Counter('double_reservations');
/** Users who got the contested bike: one, or the race did not test anything. */
const oneBikeWinners = new Counter('one_bike_winners');

export const options = {
  setupTimeout: '5m',
  scenarios: {
    one_bike: {
      executor: 'per-vu-iterations',
      exec: 'reserveOneBike',
      vus: USERS,
      iterations: 1,
      maxDuration: '1m',
    },
    reserve: {
      executor: 'ramping-vus',
      exec: 'reserveAndCancel',
      startTime: '30s',
      startVUs: 0,
      stages: [
        { duration: RAMP, target: USERS },
        { duration: HOLD, target: USERS },
      ],
      gracefulRampDown: '10s',
    },
  },
  thresholds: {
    'http_req_duration{name:reserve}': ['p(95)<500'], // SLO1
    http_req_failed: ['rate<0.01'], // SLO3: 5xx and network errors only (lib.js)
    double_reservations: ['count==0'], // SLO4
    one_bike_winners: ['count==1'],
    checks: ['rate>0.99'],
  },
};

export function setup() {
  const racers = [];
  const users = [];
  for (let n = 1; n <= USERS; n++) {
    racers.push(endUserToken('race', n));
  }
  // __VU counts the VUs of both scenarios, up to 2 x USERS, so each VU of the load gets an account of its own.
  for (let n = 1; n <= 2 * USERS; n++) {
    users.push(endUserToken('user', n));
  }
  const bikes = availableBikes(users[0]);
  if (bikes.length < 2) {
    fail(`at least 2 available bikes are needed, found ${bikes.length}: is the simulator sending telemetry?`);
  }
  // The contested bike is reserved 2 hours ahead, so the load scenario never reaches it.
  return {
    racers,
    users,
    contested: bikes[0],
    pool: bikes.slice(1),
    racePeriod: period(120, 30),
    // Every racer waits for the same instant, so the 50 requests arrive together.
    fireAt: Date.now() + 15_000,
  };
}

export function reserveOneBike(data) {
  const wait = (data.fireAt - Date.now()) / 1000;
  if (wait > 0) {
    sleep(wait);
  }
  // One iteration per VU: the iteration number of the scenario picks a different racer for each.
  const token = data.racers[exec.scenario.iterationInTest];
  const res = http.post(`${BASE_URL}/api/reservations`,
    JSON.stringify({ bikeId: data.contested, ...data.racePeriod }),
    { ...authHeaders(token), tags: { name: 'reserve' } });
  check(res, { 'contested bike: reserved or refused with 409': (r) => r.status === 201 || r.status === 409 });
}

export function reserveAndCancel(data) {
  const token = data.users[__VU - 1];
  const bikeId = data.pool[Math.floor(Math.random() * data.pool.length)];
  // A short period at a random time of the next 20 hours, so most requests find the bike free.
  const res = http.post(`${BASE_URL}/api/reservations`,
    JSON.stringify({ bikeId, ...period(180 + Math.floor(Math.random() * 1000), 30) }),
    { ...authHeaders(token), tags: { name: 'reserve' } });
  check(res, { 'reserve: 201, or 409 when the bike or the user is busy': (r) => r.status === 201 || r.status === 409 });
  if (res.status === 201) {
    const cancel = http.post(`${BASE_URL}/api/reservations/${res.json('id')}/cancel`, null,
      { ...authHeaders(token), tags: { name: 'cancel' } });
    check(cancel, { 'cancel: 200': (r) => r.status === 200 });
  }
  sleep(1);
}

/** Counts who holds the contested bike for the race period, then frees it. */
export function teardown(data) {
  let holders = 0;
  for (const token of data.racers) {
    const mine = http.get(`${BASE_URL}/api/reservations`, { ...authHeaders(token), tags: { name: 'teardown' } }).json();
    for (const reservation of mine) {
      if (reservation.bikeId === data.contested && reservation.status === 'CONFIRMED') {
        holders++;
        http.post(`${BASE_URL}/api/reservations/${reservation.id}/cancel`, null,
          { ...authHeaders(token), tags: { name: 'teardown' } });
      }
    }
  }
  oneBikeWinners.add(holders);
  doubleReservations.add(Math.max(0, holders - 1));
}

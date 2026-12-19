import { check } from 'k6';
import http from 'k6/http';
import { SharedArray } from 'k6/data';
import { Counter, Rate } from 'k6/metrics';
import exec from 'k6/execution';

const rawBaseUrl = __ENV.BASE_URL;
const BASE_URL = (rawBaseUrl || '').replace(/\/+$/, '');
const PROFILE = __ENV.PROFILE || 'smoke';
const CODES_FILE = __ENV.CODES_FILE || './data/codes.json';
const TEST_EMAIL = __ENV.TEST_EMAIL || 'load-test@redir.invalid';
const TEST_PASSWORD = __ENV.TEST_PASSWORD || '';
const AUTH_TOKEN = __ENV.AUTH_TOKEN || '';
const READ_RPS = Number(__ENV.READ_RPS || 3000);
const WRITE_RPS = Number(__ENV.WRITE_RPS || 30);
const STEADY_DURATION = __ENV.STEADY_DURATION || '2m';
const HOT_TRAFFIC_RATIO = Number(__ENV.HOT_TRAFFIC_RATIO || 0.8);
const HOT_KEY_FRACTION = Number(__ENV.HOT_KEY_FRACTION || 0.2);
const MISS_RATIO = Number(__ENV.MISS_RATIO || 0);

if (!(HOT_TRAFFIC_RATIO > 0 && HOT_TRAFFIC_RATIO < 1)) {
  exec.test.abort('HOT_TRAFFIC_RATIO must be greater than 0 and less than 1');
}
if (!(HOT_KEY_FRACTION > 0 && HOT_KEY_FRACTION < 1)) {
  exec.test.abort('HOT_KEY_FRACTION must be greater than 0 and less than 1');
}
if (!(MISS_RATIO >= 0 && MISS_RATIO <= 1)) {
  exec.test.abort('MISS_RATIO must be between 0 and 1');
}
if (!Number.isFinite(READ_RPS) || READ_RPS < 1 || !Number.isFinite(WRITE_RPS) || WRITE_RPS < 1) {
  exec.test.abort('READ_RPS and WRITE_RPS must be positive numbers');
}

let codes;
try {
  codes = new SharedArray('codes', () => {
    const data = JSON.parse(open(CODES_FILE));
    if (!data || !Array.isArray(data.codes)) {
      throw new Error('Expected JSON with a codes array');
    }
    if (data.codes.length < 10) {
      throw new Error(`CODES_FILE must contain at least 10 codes; found ${data.codes.length}`);
    }
    const codePattern = /^[a-zA-Z0-9]{7}$/;
    for (let i = 0; i < data.codes.length; i += 1) {
      const code = data.codes[i];
      if (typeof code !== 'string' || !codePattern.test(code)) {
        throw new Error(`CODES_FILE contains an invalid 7-character code at index ${i}`);
      }
    }
    return data.codes;
  });
} catch (error) {
  exec.test.abort(`Unable to load CODES_FILE (${CODES_FILE}): ${error.message}`);
}

const hotCount = Math.max(1, Math.floor(codes.length * HOT_KEY_FRACTION));
const MISSING_CODE = 'zzzzzzz';
const CREATE_ROUTE = '/api/links';
const READ_OK_CB = http.expectedStatuses(302);
const READ_MISS_CB = http.expectedStatuses(404);
const WRITE_OK_CB = http.expectedStatuses(201);
const readHotHits = new Counter('read_hot_hits');
const readColdHits = new Counter('read_cold_hits');
const readMissHits = new Counter('read_miss_hits');
const readRedirectOk = new Rate('read_redirect_ok');
const writeCreateOk = new Rate('write_create_ok');

function stages(rate, values) {
  return values.map(([multiplier, duration]) => ({
    target: multiplier === 0 ? 0 : Math.round(rate * multiplier),
    duration,
  }));
}

const rampStages = (rate) => stages(rate, [
  [0.1, '30s'],
  [0.33, '60s'],
  [0.67, '60s'],
  [1, '120s'],
  [0, '15s'],
]);
const stressStages = (rate) => stages(rate, [
  [0.5, '30s'],
  [1, '60s'],
  [1.5, '60s'],
  [2, '60s'],
  [0, '15s'],
]);

const readScenario = {
  exec: 'readRedirect',
  timeUnit: '1s',
  gracefulStop: '15s',
  tags: { endpoint: 'read' },
};
// Ramp/steady reads preallocate for 100 ms and cap at 500 ms expected latency:
// VUs = offered RPS × expected response time in seconds.
const writeScenario = {
  exec: 'createShortUrl',
  timeUnit: '1s',
  gracefulStop: '15s',
  tags: { endpoint: 'write' },
};
// Writes reserve at least 5 VUs and allow up to 3.5 × write RPS for slower
// responses, preventing ordinary latency variation from dropping iterations.

if (PROFILE === 'smoke') {
  readScenario.executor = 'constant-arrival-rate';
  Object.assign(readScenario, { rate: 10, duration: '15s', preAllocatedVUs: 10, maxVUs: 50 });
  writeScenario.executor = 'constant-arrival-rate';
  Object.assign(writeScenario, { rate: 1, duration: '15s', preAllocatedVUs: 5, maxVUs: 10 });
} else if (PROFILE === 'ramp') {
  readScenario.executor = 'ramping-arrival-rate';
  Object.assign(readScenario, {
    startRate: Math.round(READ_RPS * 0.1),
    stages: rampStages(READ_RPS),
    preAllocatedVUs: Math.ceil(READ_RPS * 0.1),
    maxVUs: Math.ceil(READ_RPS * 0.5),
  });
  writeScenario.executor = 'ramping-arrival-rate';
  Object.assign(writeScenario, {
    startRate: Math.round(WRITE_RPS * 0.1),
    stages: rampStages(WRITE_RPS),
    preAllocatedVUs: Math.max(5, Math.ceil(WRITE_RPS * 0.5)),
    maxVUs: Math.max(20, Math.ceil(WRITE_RPS * 3.5)),
  });
} else if (PROFILE === 'steady') {
  readScenario.executor = 'constant-arrival-rate';
  Object.assign(readScenario, {
    rate: READ_RPS,
    duration: STEADY_DURATION,
    preAllocatedVUs: Math.ceil(READ_RPS * 0.1),
    maxVUs: Math.ceil(READ_RPS * 0.5),
  });
  writeScenario.executor = 'constant-arrival-rate';
  Object.assign(writeScenario, {
    rate: WRITE_RPS,
    duration: STEADY_DURATION,
    preAllocatedVUs: Math.max(5, Math.ceil(WRITE_RPS * 0.5)),
    maxVUs: Math.max(20, Math.ceil(WRITE_RPS * 3.5)),
  });
} else if (PROFILE === 'stress') {
  readScenario.executor = 'ramping-arrival-rate';
  Object.assign(readScenario, {
    startRate: Math.round(READ_RPS * 0.5),
    stages: stressStages(READ_RPS),
    // At 0.5x load, 500 ms expected latency needs 0.25x baseline VUs;
    // peak 2x load at 500 ms needs 1x baseline VUs (Little's Law).
    preAllocatedVUs: Math.ceil(READ_RPS * 0.25),
    maxVUs: Math.ceil(READ_RPS),
  });
  writeScenario.executor = 'ramping-arrival-rate';
  Object.assign(writeScenario, {
    startRate: Math.round(WRITE_RPS * 0.5),
    stages: stressStages(WRITE_RPS),
    preAllocatedVUs: Math.max(5, Math.ceil(WRITE_RPS * 0.5)),
    maxVUs: Math.max(20, Math.ceil(WRITE_RPS * 3.5)),
  });
} else {
  exec.test.abort(`Unknown PROFILE "${PROFILE}"; use smoke, ramp, steady, or stress`);
}

export const options = {
  discardResponseBodies: true,
  noConnectionReuse: false,
  setupTimeout: '60s',
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
  scenarios: {
    reads: readScenario,
    writes: writeScenario,
  },
  thresholds: {
    'http_req_failed{endpoint:read}': ['rate<0.01'],
    'http_req_failed{endpoint:write}': ['rate<0.01'],
    'http_req_duration{endpoint:read}': ['p(95)<50', 'p(99)<150'],
    'http_req_duration{endpoint:write}': ['p(95)<200', 'p(99)<500'],
    dropped_iterations: ['count==0'],
    checks: ['rate>0.99'],
  },
};

function responseLocation(response) {
  const header = response.headers.Location || response.headers.location;
  if (Array.isArray(header)) {
    return header.find((value) => typeof value === 'string' && value.length > 0) || '';
  }
  return typeof header === 'string' ? header : '';
}

function parseToken(response) {
  try {
    const body = JSON.parse(response.body || 'null');
    return body && typeof body.token === 'string' ? body.token : '';
  } catch (_) {
    return '';
  }
}

function authRequest(route, payload) {
  return http.post(`${BASE_URL}${route}`, JSON.stringify(payload), {
    headers: { 'Content-Type': 'application/json' },
    responseType: 'text',
    timeout: '5s',
    tags: { endpoint: 'auth' },
  });
}

export function setup() {
  if (!BASE_URL) {
    exec.test.abort('BASE_URL is required');
  }
  if (!AUTH_TOKEN && !TEST_PASSWORD) {
    exec.test.abort('TEST_PASSWORD is required when AUTH_TOKEN is not set');
  }

  let token = AUTH_TOKEN;
  if (!token) {
    const credentials = { email: TEST_EMAIL, password: TEST_PASSWORD };
    let response = authRequest('/api/auth/login', credentials);
    if (response.status === 401) {
      response = authRequest('/api/auth/register', {
        username: 'Redir Load Test',
        ...credentials,
      });
      if (response.status === 409) {
        response = authRequest('/api/auth/login', credentials);
      }
    }
    if (response.status !== 200 && response.status !== 201) {
      exec.test.abort(`Load-test authentication failed with HTTP ${response.status}`);
    }
    token = parseToken(response);
    if (!token) {
      exec.test.abort('Authentication response did not contain a non-empty token');
    }
  }

  const sanity = http.get(`${BASE_URL}/${codes[0]}`, {
    redirects: 0,
    timeout: '5s',
    responseType: 'text',
    responseCallback: READ_OK_CB,
    tags: { name: 'GET /{shortCode}', endpoint: 'read', tier: 'sanity' },
  });
  const location = responseLocation(sanity);
  if (sanity.status !== 302 || !location) {
    exec.test.abort(`Sanity redirect failed: expected HTTP 302 with Location, got HTTP ${sanity.status}`);
  }

  if (MISS_RATIO > 0) {
    const missing = http.get(`${BASE_URL}/${MISSING_CODE}`, {
      redirects: 0,
      timeout: '5s',
      responseType: 'text',
      responseCallback: READ_MISS_CB,
      tags: { name: 'GET /{shortCode}', endpoint: 'read', tier: 'miss-preflight' },
    });
    if (missing.status !== 404) {
      exec.test.abort(`MISS_RATIO requires ${MISSING_CODE} to be absent; preflight returned HTTP ${missing.status}`);
    }
  }

  return { token };
}

function chooseReadCode() {
  if (MISS_RATIO > 0 && Math.random() < MISS_RATIO) {
    return { code: MISSING_CODE, tier: 'miss' };
  }
  if (Math.random() < HOT_TRAFFIC_RATIO) {
    readHotHits.add(1);
    return { code: codes[Math.floor(Math.random() * hotCount)], tier: 'hot' };
  }
  readColdHits.add(1);
  return {
    code: codes[hotCount + Math.floor(Math.random() * (codes.length - hotCount))],
    tier: 'cold',
  };
}

export function readRedirect() {
  const selected = chooseReadCode();
  if (selected.tier === 'miss') {
    readMissHits.add(1);
  }
  const expectedStatus = selected.tier === 'miss' ? 404 : 302;
  const response = http.get(`${BASE_URL}/${selected.code}`, {
    redirects: 0,
    timeout: '5s',
    tags: {
      name: 'GET /{shortCode}',
      endpoint: 'read',
      tier: selected.tier,
    },
    responseCallback: selected.tier === 'miss' ? READ_MISS_CB : READ_OK_CB,
  });
  const redirected = response.status === 302 && Boolean(responseLocation(response));
  const expectedResponse = selected.tier === 'miss'
    ? response.status === 404
    : redirected;
  readRedirectOk.add(redirected);
  check(response, {
    'read returned expected status': (res) => res.status === expectedStatus,
    ...(selected.tier === 'miss'
      ? {}
      : { 'redirect includes Location header': () => Boolean(responseLocation(response)) }),
  });
  return expectedResponse;
}

export function createShortUrl(data) {
  const uniquePath = `${exec.vu.idInTest}-${exec.scenario.iterationInTest}`;
  const params = {
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${data.token}`,
    },
    timeout: '5s',
    tags: { name: `POST ${CREATE_ROUTE}`, endpoint: 'write' },
    responseCallback: WRITE_OK_CB,
  };
  if (PROFILE === 'smoke') {
    params.responseType = 'text';
  }

  const response = http.post(
    `${BASE_URL}${CREATE_ROUTE}`,
    JSON.stringify({ longUrl: `https://example.com/redir-load-test/write/${uniquePath}` }),
    params,
  );
  let success = response.status === 201;
  const checks = { 'write returned HTTP 201': (res) => res.status === 201 };
  if (PROFILE === 'smoke') {
    let code = '';
    try {
      const body = JSON.parse(response.body || 'null');
      code = body && typeof body.shortUrl === 'string' ? body.shortUrl : '';
    } catch (_) {
      code = '';
    }
    success = success && /^[a-zA-Z0-9]{7}$/.test(code);
    checks['write returned a 7-character shortUrl'] = () => /^[a-zA-Z0-9]{7}$/.test(code);
  }
  writeCreateOk.add(success);
  check(response, checks);
  return success;
}

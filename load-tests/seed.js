#!/usr/bin/env node

import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';

const baseUrl = process.env.BASE_URL?.replace(/\/+$/, '');
const email = process.env.TEST_EMAIL || 'load-test@redir.invalid';
const password = process.env.TEST_PASSWORD;
const username = process.env.TEST_USERNAME || 'Redir Load Test';
const outputFile = process.env.CODES_FILE || './data/codes.json';

function cliValue(name) {
  const index = process.argv.indexOf(`--${name}`);
  return index >= 0 ? process.argv[index + 1] : undefined;
}

function positiveInteger(value, name) {
  const parsed = Number(value);
  if (!Number.isSafeInteger(parsed) || parsed < 1) {
    throw new Error(`${name} must be a positive integer`);
  }
  return parsed;
}

const seedCount = positiveInteger(cliValue('count') || process.env.SEED_COUNT || '10000', 'SEED_COUNT');
const concurrency = positiveInteger(cliValue('concurrency') || process.env.SEED_CONCURRENCY || '20', 'SEED_CONCURRENCY');

if (!baseUrl) {
  throw new Error('BASE_URL is required');
}
if (!password) {
  throw new Error('TEST_PASSWORD is required');
}

async function requestJson(route, payload) {
  const response = await fetch(`${baseUrl}${route}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(15000),
  });
  const text = await response.text();
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    body = null;
  }
  return { status: response.status, body, text };
}

async function authenticate() {
  const credentials = { email, password };
  let result = await requestJson('/api/auth/login', credentials);
  if (result.status === 401) {
    result = await requestJson('/api/auth/register', {
      username,
      ...credentials,
    });
    if (result.status === 409) {
      result = await requestJson('/api/auth/login', credentials);
    }
  }
  if (result.status !== 200 && result.status !== 201) {
    throw new Error(`Authentication failed with HTTP ${result.status}: ${result.text}`);
  }
  if (typeof result.body?.token !== 'string' || !result.body.token) {
    throw new Error('Authentication response did not contain a non-empty token');
  }
  return result.body.token;
}

async function createSeedUrl(token, index) {
  const response = await fetch(`${baseUrl}/api/links`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`,
    },
    body: JSON.stringify({
      longUrl: `https://example.com/redir-load-test/seed/${index}`,
    }),
    signal: AbortSignal.timeout(15000),
  });
  const text = await response.text();
  if (response.status !== 201) {
    throw new Error(`Seed request ${index} failed with HTTP ${response.status}: ${text}`);
  }
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    throw new Error(`Seed request ${index} returned invalid JSON`);
  }
  if (typeof body.shortUrl !== 'string' || !/^[a-zA-Z0-9]{7}$/.test(body.shortUrl)) {
    throw new Error(`Seed request ${index} returned an invalid shortUrl`);
  }
  return body.shortUrl;
}

async function main() {
  const token = await authenticate();
  const codes = new Array(seedCount);
  let nextIndex = 0;
  const worker = async () => {
    while (true) {
      const index = nextIndex;
      nextIndex += 1;
      if (index >= seedCount) return;
      codes[index] = await createSeedUrl(token, index);
    }
  };

  await Promise.all(
    Array.from({ length: Math.min(concurrency, seedCount) }, () => worker()),
  );

  const uniqueCodes = new Set(codes);
  if (uniqueCodes.size !== seedCount) {
    throw new Error(`Expected ${seedCount} unique short codes; got ${uniqueCodes.size}`);
  }
  const resolvedOutput = path.resolve(outputFile);
  await mkdir(path.dirname(resolvedOutput), { recursive: true });
  await writeFile(
    resolvedOutput,
    `${JSON.stringify({ codes, count: codes.length }, null, 2)}\n`,
    'utf8',
  );
  console.log(`Wrote ${codes.length} short codes to ${resolvedOutput}`);
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});

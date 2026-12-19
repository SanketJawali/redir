# Redir k6 load tests

This suite exercises the API contract in `AuthController`, `LinkController`, and
`BaseController`: `POST /api/auth/{login,register}`, `POST /api/links`, and
`GET /{shortCode}`. It expects create status `201`, redirect status `302`,
missing-code status `404`, and the `shortUrl` response field.

## Requirements and setup

- Node.js 20+ (for `seed.js` native `fetch`) and k6 v2.x.
- Run a **dedicated load generator EC2 instance** in the target's VPC, pointed
  at the target's private IP. Do not generate full load from a developer
  workstation or from the target host; local CPU/network contention skews
  results.
- On the load generator, raise the open-file limit before running k6:

  ```sh
  ulimit -n 65535
  ```

- Supply the dedicated load-test user's credentials; never put real credentials
  in this repository. The scripts register the user if login returns `401`.

## Seed data

Run from the repository root. The default seed count is 10,000; set `SEED_COUNT`
or pass `--count` to override. `--concurrency` (or `SEED_CONCURRENCY`) defaults
to 20 concurrent requests.

```sh
export BASE_URL="http://<target-private-host>:8080"
export TEST_EMAIL="load-test@example.invalid"
export TEST_PASSWORD="<dedicated-test-password>"
export CODES_FILE="./load-tests/data/codes.json"
node load-tests/seed.js
```

For a small seed:

```sh
SEED_COUNT=50 node load-tests/seed.js
# Or: node load-tests/seed.js --count 50 --concurrency 10
```

The JSON output is `{ "codes": ["..."], "count": N }`. By default, Redir's
`CACHE_TTL_SECONDS=86400` means 10,000 keys can warm completely in about
2 minutes at 3,000 RPS. Use 100,000+ seeded keys or `MISS_RATIO > 0` when
testing cache-miss/database pressure. Miss testing preflights the deterministic
code `zzzzzzz` and refuses to proceed if that code already exists.

## Run profiles

Set the common variables once in your shell:

```sh
export BASE_URL="http://<target-private-host>:8080"
export TEST_EMAIL="load-test@example.invalid"
export TEST_PASSWORD="<dedicated-test-password>"
export CODES_FILE="./load-tests/data/codes.json"
```

After seeding, inspect the script and run a smoke test:

```sh
k6 inspect --include-system-env-vars load-tests/redir.k6.js
k6 run --include-system-env-vars -e PROFILE=smoke load-tests/redir.k6.js
```

The profiles are launched with:

```sh
k6 run --include-system-env-vars -e PROFILE=ramp load-tests/redir.k6.js
k6 run --include-system-env-vars -e PROFILE=steady load-tests/redir.k6.js
k6 run --include-system-env-vars -e PROFILE=stress load-tests/redir.k6.js
```

`smoke` offers 10 reads/s and 1 write/s for 15 seconds. `ramp` rises through
0.1x, 0.33x, 0.67x, and 1.0x of the configured rates. `steady` holds the
configured rates for `STEADY_DURATION` (default `2m`). `stress` scales to 2x
the configured rates. Defaults are 3,000 reads/s and 30 writes/s, a 100:1
read/write ratio. Set `READ_RPS`, `WRITE_RPS`, `STEADY_DURATION`,
`HOT_TRAFFIC_RATIO`, `HOT_KEY_FRACTION`, and optionally `MISS_RATIO` as needed.
Hot traffic (default 80%) is sampled from the first 20% of codes; the remaining
reads use the cold slice. `AUTH_TOKEN` can supply a pre-fetched JWT and skip
login/register in k6 setup.

The arrival-rate executors are open-model: they keep the offered rate independent
of response time. Ramp/steady read VUs are sized for 100 ms pre-allocation and
500 ms maximum expected latency (`VUs = RPS × latency`). Stress reads allocate
for 0.5x load at 500 ms and cap VUs for peak 2x load at 500 ms. Writes use at
least 5 preallocated VUs and the configured maximum of
`max(20, ceil(WRITE_RPS × 3.5))`. A nonzero `dropped_iterations` count means the
generator could not sustain the requested arrival rate or reached its VU cap.

## Interpreting results and cost

At 30 writes/s for a 120-second full-rate ramp stage, a run creates about 3,600
URL rows (and a steady 2-minute run creates the same amount). Writes are not
deduplicated, so each request creates a distinct long URL. Review CloudWatch
metrics for the application EC2 instance, RDS/PostgreSQL, and Valkey alongside
k6 output: rising `http_req_waiting` points to server-side queueing/response
time, `http_req_duration` includes the full request, and
`dropped_iterations` indicates the load generator/VU cap failed to deliver the
offered rate. Check CPU, network, database connections/latency, and cache
evictions/hit rate when correlating bottlenecks.

Do not leave a `t3.small` load generator running unsupervised; sustained load
uses CPU credits and incurs cloud cost. Stop the instance and clean up test
data when the run is complete.

## Cleanup test rows

Use the email supplied as `TEST_EMAIL`. This deletes links created by that user
and any remaining rows bearing the suite's reserved test URL prefix, then
optionally removes the dedicated user:

```sql
BEGIN;
DELETE FROM urls
WHERE creator_id = (SELECT id FROM users WHERE lower(email) = lower('load-test@example.invalid'))
   OR long_url LIKE 'https://example.com/redir-load-test/%';
DELETE FROM users
WHERE lower(email) = lower('load-test@example.invalid');
COMMIT;
```

The database has no unique constraint on `long_url`; short codes are unique.

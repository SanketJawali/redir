# Redir load tests

This folder contains a Node.js seeder (`seed.js`), a k6 test (`redir.k6.js`), and a Zsh runner (`run.zsh`). The seeder creates short links and saves their codes; k6 then sends concurrent redirect reads and link-creation writes to the target API, checking expected HTTP responses.

## Requirements

- A running Redir service reachable at `BASE_URL`
- Node.js 20+, k6 2.x, and Zsh
- A dedicated load-test account (the scripts log in, or register it if it does not exist)

For realistic high-load runs, use a separate load generator near the target rather than running the test on the app server.

## Quick start

From the repository root, configure the target and test account, then seed data and run a smoke test:

```zsh
export BASE_URL="http://localhost:8080"
export TEST_EMAIL="load-test@example.invalid"
export TEST_PASSWORD="your-test-password"

./load-tests/run.zsh seed-smoke
```

This creates 10,000 links by default, writes their short codes to `load-tests/data/codes.json`, then runs the 15-second smoke profile. Seeded and test-created links remain in the database after the run.

## Run a profile

```zsh
./load-tests/run.zsh inspect  # Validate the k6 script
./load-tests/run.zsh seed    # Seed links only
./load-tests/run.zsh smoke   # Quick check: 10 reads/s + 1 write/s for 15s
./load-tests/run.zsh ramp    # Increase traffic in stages
./load-tests/run.zsh steady  # Hold configured rates
./load-tests/run.zsh stress  # Ramp up to 2x configured rates
```

The default steady rates are 3,000 redirect reads/s and 30 link creations/s for 2 minutes. For example, lower the rates and run steady for 5 minutes:

```zsh
READ_RPS=500 WRITE_RPS=10 STEADY_DURATION=5m ./load-tests/run.zsh steady
```

Reads sample seeded codes (80% from the first 20% of codes by default); they expect redirects (`302`). Writes create new links and expect `201`. To include not-found reads, set `MISS_RATIO` between `0` and `1`; the script first verifies that its reserved code `zzzzzzz` returns `404`.

## Configure and interpret

Common settings: `SEED_COUNT` (default `10000`), `SEED_CONCURRENCY` (default `20`), `READ_RPS`, `WRITE_RPS`, `STEADY_DURATION`, `HOT_TRAFFIC_RATIO`, `HOT_KEY_FRACTION`, and `MISS_RATIO`. Use `./load-tests/run.zsh help` for the command list. Seeding also accepts CLI overrides, for example:

```zsh
SEED_COUNT=50 ./load-tests/run.zsh seed
# or: ./load-tests/run.zsh seed --count 50 --concurrency 10
```

k6 reports request latency, failures, checks, and dropped iterations in the terminal. The test expects fewer than 1% failed requests, latency thresholds to pass, and no dropped iterations. A dropped iteration means the generator could not sustain the requested rate or reached its VU limit. Clean up the test user's links and account when finished; test writes create persistent database rows.

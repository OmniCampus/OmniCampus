# Tear models

Model-based (MBT) checks for the state and concurrency bugs found by the tear models:
reservations and rides, no-show fines, plan payment deadlines, rule audit chains, waiting-list
priority and maintenance tickets.

## Local only: never against the VM

These models call `sql()` in `support.ts`, which runs `docker exec ... psql` with `UPDATE` and
`DELETE` statements against the database, including deleting `rule_changes` and
`rule_overrides` rows and changing bikes, reservations and waiting lists. Run them **only
against a local stack** (for example `docker compose` with the `demo` profile and the local
`omnicampus-db` container). Never point `OMNICAMPUS_URL` or `OMNICAMPUS_DB_CONTAINER` at the
course VM or any shared or production database.

## Running

Start the local stack with the demo profile, then from `frontend/`:

```sh
DEMO_PASSWORD=<local demo password> npm run test:tear
```

`DEMO_PASSWORD` is required; the models stop with an error when it is missing and have no
default.

Optional environment variables:

- `OMNICAMPUS_URL`: base URL of the local app, default `http://127.0.0.1:8080`.
- `OMNICAMPUS_DB_CONTAINER`: local database container name, default `omnicampus-db`.

## Why `@anomaly/tear`

`@anomaly/tear` is a dev-only dependency used for model-based exploration of the API against the
local stack. It is MIT-licensed (checked before adding, per `AGENTS.md`) and is not part of the
SPA bundle or the production runtime. It is a 0.x package with platform binaries, so it stays
in the frontend `devDependencies`, the models stay out of the normal test build, and the
dependency should be upgraded deliberately.

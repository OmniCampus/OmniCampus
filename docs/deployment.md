# Deploying OmniCampus to the course VM

After each merge to `main`, the [CI workflow](../.github/workflows/ci.yml) tests the code, publishes the two images and, once the steps below are done, runs [scripts/deploy.sh](../scripts/deploy.sh) on the VM. The runner on the VM asks GitHub for work, so no port has to be open for it.

## 1. Prepare the VM (once)

1. Check that it reaches GitHub and the image registry, and that port 80 is open for whoever sees the demo (the nginx reverse proxy is the only published port; the app itself is not published):

   ```bash
   curl -sI https://github.com | head -1
   curl -sI https://ghcr.io | head -1
   ```

2. Install [Docker Engine with the Compose plugin](https://docs.docker.com/engine/install/). `docker compose version` must be 2.24.4 or later, because the production override uses `ports: !reset []`; `scripts/deploy.sh` checks it before deploying.
3. Create a user for the runner. It has no password login and no `sudo`; being in the `docker` group is what lets it deploy, and is as powerful as root, so nothing else should live on this VM:

   ```bash
   sudo useradd --create-home --shell /bin/bash github-runner
   sudo usermod -aG docker github-runner
   ```

## 2. Protect the repository (once, before the runner)

The repository is public, and a self-hosted runner executes what a workflow tells it to. A pull request from a fork can change a workflow and ask for our runner, so:

1. *Settings → Actions → General → Approval for running fork pull request workflows*: choose **Require approval for all external contributors**. Nobody approves a run that touches `.github/` without reading it.
2. *Settings → Environments → New environment*: `production`, with *Deployment branches* limited to `main`.
3. In that environment, add the secrets:

   | Secret | Value |
   |---|---|
   | `DB_PASSWORD` | `openssl rand -hex 24` |
   | `APP_JWT_SECRET` | `openssl rand -hex 48` |
   | `DEMO_PASSWORD` | the password of the demo accounts, at least 8 characters |
   | `STRIPE_SECRET_KEY` | your Stripe **test mode** secret key (`sk_test_...`) |
   | `GRAFANA_ADMIN_PASSWORD` | the Grafana admin password, `openssl rand -hex 16`; viewers use the anonymous Viewer role |

   `DEMO_PASSWORD` is also needed as a repository secret, because the [load tests](../.github/workflows/load.yml) use it outside the environment. `GRAFANA_ADMIN_PASSWORD` is only needed in the `production` environment, as the deploy job passes it to the Grafana container.

   **Stripe test keys.** In the [Stripe Dashboard](https://dashboard.stripe.com/test/apikeys), make sure the
   account is in **Test mode** (toggle in the top right), then open *Developers → API keys*. Copy the
   **Publishable key** (`pk_test_...`) and the **Secret key** (`sk_test_...`). Never use `sk_live_...` or
   `pk_live_...`. The secret key goes in the `production` environment secrets; the publishable key is not
   secret and goes in *Settings → Secrets and variables → Actions → Variables* as
   `STRIPE_PUBLISHABLE_KEY` (the `images` job passes it to the SPA build). **Both** the `STRIPE_SECRET_KEY`
   secret and the `STRIPE_PUBLISHABLE_KEY` variable must be set before merging Stripe mode: without the
   publishable key the SPA falls back to the raw-token form, while the Stripe backend only accepts `pm_...`
   tokens and refuses the demo token. The deployed app runs with `PAYMENTS_PROVIDER=stripe` by default and
   only moves test money: use [Stripe test cards](https://docs.stripe.com/testing) such as
   `4242 4242 4242 4242` (success), `4000 0000 0000 0341` (saved, but every payment is declined) and
   `4000 0000 0000 0002` (declined already when it is saved), with any future expiry and any CVC.
   The `images` job stops a deployment in Stripe mode when the publishable key is missing.

   Add `GRAFANA_ADMIN_PASSWORD` to the `production` environment **before** merging the observability stack to `main` and before any deploy: `scripts/deploy.sh` stops with `not set: GRAFANA_ADMIN_PASSWORD` if it is missing, and [docker-compose.prod.yml](../docker-compose.prod.yml) refuses to start Grafana without it. Do not put the value in the repository.

## 3. Register the runner (once)

*Settings → Actions → Runners → New self-hosted runner → Linux* shows the download commands and a token that is valid for one hour. Run them as `github-runner`, and add our label:

```bash
./config.sh --url https://github.com/OmniCampus/OmniCampus --token <token from the page> --name omnicampus-vm --labels omnicampus-vm --unattended
```

Then, as a user with `sudo`, install it as a service so it starts with the VM:

```bash
cd ~github-runner/actions-runner
sudo ./svc.sh install github-runner
sudo ./svc.sh start
```

The runner shows as *Idle* on the same page.

## 4. Turn the deployment on

*Settings → Secrets and variables → Actions → Variables*: add `DEPLOY_ENABLED` with the value `true` and
`STRIPE_PUBLISHABLE_KEY` with your Stripe test publishable key (`pk_test_...`). The next merge to `main`
deploys. To deploy without waiting for one, re-run all the jobs of the last run of `main` (the `images` job
needs the publishable-key variable set before the rebuilt SPA can show the Stripe card box).

Before merging or deploying a change that adds observability, confirm that the `production` environment has the `GRAFANA_ADMIN_PASSWORD` secret: the deploy job fails before starting the stack without it.

For the first deployment of the observability stack, have someone with access to the VM available: going back only swaps the platform and simulator images, and the proxy is new, so if port 80 is taken or `deploy/nginx.conf` is wrong the deploy cannot recover by itself (see below).

When the run is green, open `http://<vm>/`, `http://<vm>/swagger-ui.html` and `http://<vm>/grafana/` from outside the VM, put the links in the [README](../README.md), and start the **Load tests** workflow (QA Manual 5.4).

## Observability (D6)

The production override also starts Prometheus, the blackbox exporter and Grafana on the VM, all behind the nginx proxy:

- **Grafana** is served at `http://<vm>/grafana/`. Anonymous viewers see the provisioned *OmniCampus SLOs* dashboard read-only and can also run PromQL queries through `/grafana/api/ds/query`; the admin account uses `GRAFANA_ADMIN_PASSWORD` for editing dashboards and alert rules. Alert rules are evaluated in Grafana and shown in its alert list; no external notification contact point is configured.
- **Prometheus** scrapes the platform's `/actuator/prometheus` every 15 seconds and uses the blackbox exporter to probe `/actuator/health` every 30 seconds (SLO7). Its data is kept for 45 days in the `omnicampus-prometheus-data` volume.
- The measures are aggregates with no personal data. Neither Prometheus nor the blackbox exporter publishes a port, and the proxy returns 403 for `/actuator/prometheus` from outside, but anonymous Grafana viewers can query the same metrics through Grafana.

## What the script does

1. It pulls the platform and simulator images of the commit. The four pinned third-party images (proxy, Prometheus, blackbox exporter and Grafana) are pulled only when missing (`pull --policy missing`), so a Docker Hub rate limit or outage does not stop a deploy once they are on the VM.
2. It starts the services with `docker compose up -d --no-build --remove-orphans` and then force-recreates proxy, Prometheus, blackbox exporter and Grafana (`up -d --no-build --force-recreate --no-deps ...`), so changes to their single-file mounted configs take effect even when the checkout replaces the file; Flyway migrates the database.
3. It waits up to 3 minutes for `/actuator/health` to report `UP` through the proxy.
4. It checks the platform as a user would: the web page, the login of the demo operator and the list of terminals.
5. If any step fails, it prints the logs, starts the last version that passed again, and the run ends red. The version is remembered in `~/.omnicampus/deployed-tag`.

Going back does not undo a migration. An earlier version runs on the newer schema as long as the migration only added things, so a migration that removes or renames a column is split in two releases.

Moving a VM that was already running the simulated gateway to Stripe test mode: old demo cards (`tok_demo`) and payment rows have no Stripe customer or PaymentIntent reference. Reset the demo data once after switching (`docker compose -p omnicampus down --volumes`, which deletes the database) so the demo seeder registers Stripe's test PaymentMethod (`pm_card_visa`) and creates the plan through Stripe, or have each user save a new card on the Plans page before paying. **Agree with the team when that reset happens**: it deletes the whole database, not only the demo rows.

**Back out to the simulated gateway.** The default provider is Stripe, but the production override reads
`PAYMENTS_PROVIDER` from the environment (`${PAYMENTS_PROVIDER:-stripe}`), so the team can fall back without a
new release: set the repository variable `PAYMENTS_PROVIDER` to `simulated` and re-run the `deploy` job
(or run `PAYMENTS_PROVIDER=simulated scripts/deploy.sh` on the VM with the current `IMAGE_TAG`). No database
reset is needed to fall back; set `PAYMENTS_PROVIDER` back to `stripe` (or remove it) once Stripe is healthy.

Going back also does not cover the proxy: the rollback starts the previous images with the current compose files, and the previous platform no longer publishes port 8080. If the proxy or its config is what fails (port 80 taken, bad `deploy/nginx.conf`), going back fails too and the site stays down. Recover by hand on the VM with the deployment environment variables set: read `docker compose -p omnicampus ps` and `docker compose -p omnicampus logs proxy prometheus blackbox-exporter grafana`, fix `deploy/nginx.conf` or free port 80, then run `docker compose -p omnicampus -f docker-compose.yml -f docker-compose.prod.yml up -d --no-build --force-recreate --no-deps proxy prometheus blackbox-exporter grafana` and deploy again.

## When something goes wrong

| Symptom | Cause and what to do |
|---|---|
| The `deploy` job waits and never starts | The runner is offline: `sudo ./svc.sh status` in its folder |
| `not set: …` | A secret of step 2 is missing |
| `password authentication failed` in the logs | `DB_PASSWORD` was changed after the first start. PostgreSQL keeps the first one: put it back, or change it in the database too |
| `the demo operator cannot log in` | `DEMO_PASSWORD` was changed after the first start, and the accounts keep the first one: put it back |
| `… failed and there is no earlier version to go back to` | The first deployment failed, and its containers are left running so the cause can be seen: `docker compose -p omnicampus logs app`. Fix it and deploy again |
| `/grafana/` shows a blank page or a redirect loop | The proxy or Grafana did not start, or the root URL does not end in `/grafana/`: `docker compose -p omnicampus logs proxy grafana` |
| Port 80 is taken, or `/` does not answer after a deploy | The proxy failed to start or its config is wrong; going back cannot fix the proxy: check `docker ps` and `docker compose -p omnicampus logs proxy`, free port 80 or fix `deploy/nginx.conf`, and recreate the proxy as described above |
| Start again with fresh demo data | On the VM, `docker compose -p omnicampus down --volumes`, then deploy. **It deletes the whole database and the observability history** |

# Deploying OmniCampus to the course VM

After each merge to `main`, the [CI workflow](../.github/workflows/ci.yml) tests the code, publishes the two images and, once the steps below are done, runs [scripts/deploy.sh](../scripts/deploy.sh) on the VM. The runner on the VM asks GitHub for work, so no port has to be open for it.

## 1. Prepare the VM (once)

1. Check that it reaches GitHub and the image registry, and that port 8080 is open for whoever sees the demo:

   ```bash
   curl -sI https://github.com | head -1
   curl -sI https://ghcr.io | head -1
   ```

2. Install [Docker Engine with the Compose plugin](https://docs.docker.com/engine/install/). `docker compose version` must be 2.24 or later.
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

   `DEMO_PASSWORD` is also needed as a repository secret, because the [load tests](../.github/workflows/load.yml) use it outside the environment.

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

When the run is green, open `http://<vm>:8080` and `http://<vm>:8080/swagger-ui.html` from outside the VM, put both links in the [README](../README.md), and start the **Load tests** workflow (QA Manual 5.4).

## What the script does

1. It pulls the images of the commit and starts them; Flyway migrates the database.
2. It waits up to 3 minutes for `/actuator/health` to report `UP`.
3. It checks the platform as a user would: the web page, the login of the demo operator and the list of terminals.
4. If any step fails, it prints the logs, starts the last version that passed again, and the run ends red. The version is remembered in `~/.omnicampus/deployed-tag`.

Going back does not undo a migration. An earlier version runs on the newer schema as long as the migration only added things, so a migration that removes or renames a column is split in two releases.

Moving a VM that was already running the simulated gateway to Stripe test mode: old demo cards (`tok_demo`) and payment rows have no Stripe customer or PaymentIntent reference. Reset the demo data once after switching (`docker compose -p omnicampus down --volumes`, which deletes the database) so the demo seeder registers Stripe's test PaymentMethod (`pm_card_visa`) and creates the plan through Stripe, or have each user save a new card on the Plans page before paying. **Agree with the team when that reset happens**: it deletes the whole database, not only the demo rows.

**Back out to the simulated gateway.** The default provider is Stripe, but the production override reads
`PAYMENTS_PROVIDER` from the environment (`${PAYMENTS_PROVIDER:-stripe}`), so the team can fall back without a
new release: set the repository variable `PAYMENTS_PROVIDER` to `simulated` and re-run the `deploy` job
(or run `PAYMENTS_PROVIDER=simulated scripts/deploy.sh` on the VM with the current `IMAGE_TAG`). No database
reset is needed to fall back; set `PAYMENTS_PROVIDER` back to `stripe` (or remove it) once Stripe is healthy.

## When something goes wrong

| Symptom | Cause and what to do |
|---|---|
| The `deploy` job waits and never starts | The runner is offline: `sudo ./svc.sh status` in its folder |
| `not set: …` | A secret of step 2 is missing |
| `password authentication failed` in the logs | `DB_PASSWORD` was changed after the first start. PostgreSQL keeps the first one: put it back, or change it in the database too |
| `the demo operator cannot log in` | `DEMO_PASSWORD` was changed after the first start, and the accounts keep the first one: put it back |
| `… failed and there is no earlier version to go back to` | The first deployment failed, and its containers are left running so the cause can be seen: `docker compose -p omnicampus logs app`. Fix it and deploy again |
| Start again with fresh demo data | On the VM, `docker compose -p omnicampus down --volumes`, then deploy. **It deletes the whole database** |

# OmniCampus: quality manual

**Team:** David Cálix [125043], João Silva [120610], Gabriel Riquito [126427], Afonso Santos [125834]

**Version:** v4, final delivery (I5), 2026-12-21

This manual tells a new team member which quality assurance practices the OmniCampus team follows, why, and where the evidence is. It grows with the project: practices that are decided but not yet in place are marked *Planned*, and the compliance table in section 1 is updated at the end of every iteration, before the iteration tag. Section numbers in the form "guidelines, 5" refer to the assignment guidelines; "Product Specification" refers to [productSPECS.md](productSPECS.md).

---

## 1 Practices compliance analysis

Status of each practice of the assignment guidelines (section 5). E = expected, V = valued.

| Status | Meaning |
|---|---|
| **Done** | In place and working; the evidence is linked |
| **Partial** | In place, but incomplete; the notes say what is missing |
| **Planned** | Decided and described in this manual, not yet in place; the notes give the target iteration |
| **Not yet adopted** | Valued practice still under consideration |
| **Not adopted** | Valued practice the team decided not to adopt, with the reason |

By the end of the project no practice may remain *Planned*.

| ID | Practice | Level | Status | Evidence/Notes |
|---|---|---|---|---|
| PM1 | Scrum-like management in Jira | E | Done | Jira project [SCRUM](https://omni-campus.atlassian.net/browse/SCRUM): product backlog, one sprint per iteration (Sprint 1 to Sprint 6; all 50 stories across 9 epics completed by Sprint 5, including Sprint 2: 9 stories, 32 points, 5 tasks; Sprint 3: 12 stories, 44 points, 5 tasks; Sprint 6 closes stabilization, AI practices and final reports) and the sprint board (2.2) |
| PM2 | User stories with points and acceptance criteria | E | Done | 50 stories in 9 epics (198 points), each with points and acceptance criteria; the 46 of the original backlog also have a MoSCoW priority and their business rules, Gherkin for the core stories ([backlog](requirements/epics-and-user-stories.md)) |
| PM3 | Jira linked to Git | E | Done | Story key in branch names, commits and PR titles (4.1), e.g. [PR #3](https://github.com/OmniCampus/OmniCampus/pull/3) and the `SCRUM-16` commits of [PR #2](https://github.com/OmniCampus/OmniCampus/pull/2). The GitHub for Jira app is installed: each item's development panel lists its branches, commits and pull requests, and a merged pull request moves the item to Done when its key is in the source branch (the rule's condition). An unscoped rule had closed items only named as deferred on 2026-12-02 (SCRUM-68, SCRUM-84, SCRUM-25, all reopened), so 4.1 requires the key in the branch name |
| PM4 | Burndown and velocity | E | Done | Jira generates the sprint burndown and the velocity chart (closed sprints Sprint 1 to Sprint 5): reviewed against the [SCRUM board](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1), the [Burndown chart](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1/reports/burndown-chart) and the [Velocity chart](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1/reports/velocity-chart) at the mid-iteration sync and at planning (2.2) |
| PM5 | Requirements coverage in Xray | E | Done | Xray Cloud set up in the Jira site (SCRUM-17): the app, its five issue types in project SCRUM and the optional fields. The scenarios were imported once from the `.feature` files: 74 Tests of type Cucumber in I3, each tagged with its key in the feature and, except the smoke scenario (SCRUM-92), linked to its story with the *tests* link (e.g. `@SCRUM-151` in [reservations.feature](../src/test/resources/pt/ua/tqs/omnicampus/bdd/reservations/reservations.feature)), with Test Plan [SCRUM-91](https://omni-campus.atlassian.net/browse/SCRUM-91) and first CI Test Executions [SCRUM-169](https://omni-campus.atlassian.net/browse/SCRUM-169) (Cucumber) and [SCRUM-170](https://omni-campus.atlassian.net/browse/SCRUM-170) (JUnit) on 2026-12-03. By I5 every scenario of the platform has a unique Test key (200 of 200 across 46 `.feature` files, including `SCRUM-954`; [PR #94](https://github.com/OmniCampus/OmniCampus/pull/94) and [PR #109](https://github.com/OmniCampus/OmniCampus/pull/109)); the simulator's own 4 scenarios are not in Xray. The CI run on `main` imports the Cucumber JSON and Failsafe XML into the I5 Test Plan [SCRUM-903](https://omni-campus.atlassian.net/browse/SCRUM-903) (2.3; latest `main` run [50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233) on 2026-12-21 created Test Executions [SCRUM-1188](https://omni-campus.atlassian.net/browse/SCRUM-1188) for Cucumber and [SCRUM-1189](https://omni-campus.atlassian.net/browse/SCRUM-1189) for JUnit). Coverage is reviewed in the [Traceability Report](https://omni-campus.atlassian.net/jira/apps/aabc368e-39d3-4780-bac0-728244d7a25c/58706501-3c1b-43b8-8ef3-ed808cc0378f/traceability-report-page?project.key=SCRUM&project.id=10000&ac.reportId=6b1f5d8387fd229c33c4ac67) (8 functional epics OK, 0 NOK, 0 NOTRUN; the 2 uncovered epics are the Salt Line UI epic `SCRUM-686` and placeholder `SCRUM-2`) |
| T1 | BDD: Gherkin scenarios automated with Cucumber | E | Done | On `main` on 2026-12-21 ([run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233)): 46 feature files with 249 scenario runs, all passing and tagged with Xray Test keys. At the end of I4: 46 feature files with 249 scenario runs ([run 49404298077](https://github.com/OmniCampus/OmniCampus/actions/runs/49404298077), tag `iter4`), covering payments, fines, offers, the end of plans, KPIs and the backoffice besides the earlier stories. At the end of I3: 20 feature files with 87 scenario runs, including the Sprint 3 stories: [terminals on a map](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/terminals-on-a-map.feature), [priority profile](../src/test/resources/pt/ua/tqs/omnicampus/bdd/identity/priority-profile.feature), [low battery](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/low-battery.feature), [charging](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/charging.feature), [start a ride](../src/test/resources/pt/ua/tqs/omnicampus/bdd/reservations/start-ride.feature), [end a ride](../src/test/resources/pt/ua/tqs/omnicampus/bdd/reservations/end-ride.feature), [tickets](../src/test/resources/pt/ua/tqs/omnicampus/bdd/maintenance/tickets.feature), [ticket assignment](../src/test/resources/pt/ua/tqs/omnicampus/bdd/maintenance/assign-ticket.feature), [bike lifecycle](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/bike-lifecycle.feature), [plans](../src/test/resources/pt/ua/tqs/omnicampus/bdd/plans/subscribe.feature) and [waiting list](../src/test/resources/pt/ua/tqs/omnicampus/bdd/plans/waiting-list.feature). In I2, every Sprint 2 story had its Jira scenarios in a `.feature` file tagged with its key, run by Failsafe in CI ([CucumberIT](../src/test/java/pt/ua/tqs/omnicampus/bdd/CucumberIT.java)): [registration](../src/test/resources/pt/ua/tqs/omnicampus/bdd/identity/registration.feature), [login](../src/test/resources/pt/ua/tqs/omnicampus/bdd/identity/login.feature), [role-based access](../src/test/resources/pt/ua/tqs/omnicampus/bdd/identity/role-based-access.feature), [terminals](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/terminals.feature), [bikes](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/bikes.feature), [availability](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/availability.feature), [telemetry](../src/test/resources/pt/ua/tqs/omnicampus/bdd/fleet/telemetry.feature) and [reservations](../src/test/resources/pt/ua/tqs/omnicampus/bdd/reservations/reservations.feature): 35 scenario runs with the outline examples and the smoke scenarios; the simulator's [own suite](../simulator/src/test/resources/pt/ua/tqs/omnicampus/simulator/bdd/fleet-simulator.feature) has 3 more and one `@manual` scenario (5.3) |
| T2 | Unit tests for business logic | E | Done | 948 JUnit 5 and AssertJ tests run by Surefire on `main` ([run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233); 862 in I4, 342 in I3, 154 in I2), plus 181 Vitest tests (26 files) of the web UI and 48 unit tests of the simulator; business rules are tested at their boundaries, e.g. BR-04 freshness at 4:59, 5:00 and 5:01 ([BikeTest](../src/test/java/pt/ua/tqs/omnicampus/unit/BikeTest.java)), BR-06 at 119, 120 and 121 minutes ([ReservationPeriodTest](../src/test/java/pt/ua/tqs/omnicampus/unit/ReservationPeriodTest.java)), BR-32 ([TelemetryServiceTest](../src/test/java/pt/ua/tqs/omnicampus/unit/TelemetryServiceTest.java)) (4.1, 5.2) |
| T3 | Integration tests, run separately | E | Done | 913 Failsafe `*IT` tests on `main` ([run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233), covering 249 Cucumber scenario runs and 664 integration tests; 919 in I4 before the 26 Playwright journeys moved to `e2e.yml`, 351 in I3, 172 in I2), separate from the Surefire `*Test` tests, against PostgreSQL and Eclipse Mosquitto in Testcontainers: the MQTT adapter ([TelemetryIngestionIT](../src/test/java/pt/ua/tqs/omnicampus/integration/TelemetryIngestionIT.java)), 20 concurrent reservations of one bike for BR-08 and SLO4 ([ReservationIT](../src/test/java/pt/ua/tqs/omnicampus/integration/ReservationIT.java)), authorization of every endpoint; the simulator has 8 broker tests (`MqttTelemetryPublisherIT`) and 4 Cucumber scenarios (1 skipped: `@manual`). The payments are tested through the simulated gateway in the test profile: declined, unanswered and failed charges, and one charge per key ([PaymentIT](../src/test/java/pt/ua/tqs/omnicampus/integration/PaymentIT.java)); the Stripe payment adapter is unit/integration-tested against a WireMock stub of the Stripe endpoints ([StripePaymentGatewayTest](../src/test/java/pt/ua/tqs/omnicampus/unit/StripePaymentGatewayTest.java)) |
| T4 | End-to-end tests of the web UI | E | Done | Playwright for Java, in its own workflow [`e2e.yml`](../.github/workflows/e2e.yml) ([runs](https://github.com/OmniCampus/OmniCampus/actions/workflows/e2e.yml)): every night, at each tag and on demand, never on every build (5.3). The journeys: the login ([LoginJourneyIT](../src/test/java/pt/ua/tqs/omnicampus/e2e/LoginJourneyIT.java)) and, from SCRUM-26, finding a bike from the home page to a terminal's bikes, with the mouse and with the keyboard ([FindBikeJourneyIT](../src/test/java/pt/ua/tqs/omnicampus/e2e/FindBikeJourneyIT.java)). The journeys found two defects in merged code: the terminal page reloaded its data after every render, and opening it directly (a link or a reload) answered 401 (5.3). The journeys of a ride followed once the SPA had those pages: reserving, riding to another terminal, cancelling, and paying the fine that stopped a reservation ([RideJourneyIT](../src/test/java/pt/ua/tqs/omnicampus/e2e/RideJourneyIT.java)). Latest passing run on `main`: [run 50786232639](https://github.com/OmniCampus/OmniCampus/actions/runs/50786232639) (2026-12-21, 26 browser and accessibility tests) |
| T5 | SLOs checked by a k6 load test | E | Done | 7 SLOs with targets defined (SCRUM-18, [Product Specification 4.2](productSPECS.md#42-non-functional-requirements-and-slos)). SCRUM-25: [k6/reserve.js](../k6/reserve.js) (SLO1, SLO3, SLO4) and [k6/map.js](../k6/map.js) (SLO2, SLO3) with the SLO targets as thresholds, started from the [load workflow](../.github/workflows/load.yml) on the VM's runner (5.4); both passed every threshold on the VM on 2026-12-14 ([run 49354631670](https://github.com/OmniCampus/OmniCampus/actions/runs/49354631670)) and again on 2026-12-19 ([run 50495436851](https://github.com/OmniCampus/OmniCampus/actions/runs/50495436851); results in 5.4). Still to do outside k6: SLO7 is measured by the observability probe from the first deployment of the stack, on 2026-12-18 (D6, 4.3), and the simulator load run of SLO5 |
| T6 | Test-driven development | V | Done | From I3 every story is developed test-first, and the history shows it: a `SCRUM-<key> test: …` commit with the failing tests comes before the implementation, as in SCRUM-46, 47, 49, 50, 51, 54, 67, 72, 76 and 77. Before committing the implementation, the author breaks the rule once and checks that the test goes red (5.1); `AGENTS.md` gives coding agents the same rule |
| T7 | Pairwise testing | V | Done | SCRUM-27: bike availability (BR-04, BR-10, BR-11), 21 cases that cover every pair of five inputs out of 240 combinations, one parameterized test ([BikeOfferPairwiseTest](../src/test/java/pt/ua/tqs/omnicampus/unit/BikeOfferPairwiseTest.java)); a plan bike offered for short use makes it fail (5.5) |
| T8 | Automated accessibility checks | V | Done | SCRUM-27: axe-core inside the Playwright suite checks the login, register, activity (the end user's home), map, terminal, plans and profile pages against WCAG 2.1 A and AA and fails the end-to-end run on a serious or critical violation ([AccessibilityIT](../src/test/java/pt/ua/tqs/omnicampus/e2e/AccessibilityIT.java)); none today, and an image without alternative text is caught. The terminal, plans and profile pages joined with SCRUM-26 (3.4) |
| T9 | GBFS feed contract test | V | Not adopted | No GBFS feed in the MVP (Product Specification 4.3) |
| T10 | Further non-functional tests | V | Not adopted | No stress or soak tests. The load tests of T5 check the latency and error targets, and the MVP runs on one VM with demo data, where an hour of constant telemetry would say little about real use (5.4) |
| Q1 | Static analysis and coverage dashboard | E | Done | SonarQube Cloud analysis with the JaCoCo report on every CI run; [dashboard](https://sonarcloud.io/dashboard?id=OmniCampus_OmniCampus); `main` at 97.5 % line and 91.7 % branch coverage at the end of I2 ([run 44212176022](https://github.com/OmniCampus/OmniCampus/actions/runs/44212176022)), 99.0 % and 94.7 % at the end of I3 (`mvn verify -Pquality` on the branch of SCRUM-90), 98.5 % and 92.8 % at the end of I4 ([run 49404298077](https://github.com/OmniCampus/OmniCampus/actions/runs/49404298077)), and 98.5 % line and 92.9 % branch coverage on 2026-12-21 (JaCoCo report of [run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233)) (3.3) |
| Q2 | Blocking quality gate on new code | E | Done | SCRUM-16: the gate fails the build ([run 44205935481](https://github.com/OmniCampus/OmniCampus/actions/runs/44205935481) failed on `new_security_rating`; fixed in [a9b79b3](https://github.com/OmniCampus/OmniCampus/commit/a9b79b31b2b260fcaf08050ef0bdc042ed31cefb), [run 44206982729](https://github.com/OmniCampus/OmniCampus/actions/runs/44206982729) passed). Since the protection of `main`, the `CI result` check is required, so a failed gate blocks the merge (4.1) |
| Q3 | Dependency vulnerability scanning | E | Done | Trivy scans the platform, simulator and SPA dependencies on every CI build and fails on HIGH or CRITICAL with a fix ([ci.yml](../.github/workflows/ci.yml), [.trivyignore](../.trivyignore)); its first run on `main` found 1 CRITICAL (Tomcat) and 13 HIGH (Jackson 2 and 3), fixed by Spring Boot 4.1.3. Weekly Dependabot version updates in [dependabot.yml](../.github/dependabot.yml). Dependabot alerts and security updates are on (earlier alerts resolved in [PR #112](https://github.com/OmniCampus/OmniCampus/pull/112)), with no open Dependabot or CodeQL alert and no HIGH/CRITICAL Trivy finding on 2026-12-21 ([run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233)); weekly update PRs #137 to #149 were closed intentionally to freeze tested versions for delivery (3.4) |
| Q4 | Peer code review | E | Done | One approval by another member on every PR (3.2). The Sprint 2 and Sprint 3 PRs were reviewed by another member before merging, and changes were requested where a business rule was broken, e.g. BR-23 on [PR #18](https://github.com/OmniCampus/OmniCampus/pull/18) and BR-03 on [PR #30](https://github.com/OmniCampus/OmniCampus/pull/30). Stacked PRs were again merged into the branch below them instead of `main` (#17 to #24 in Sprint 3) and reached `main` through [PR #28](https://github.com/OmniCampus/OmniCampus/pull/28) and [PR #27](https://github.com/OmniCampus/OmniCampus/pull/27); the rule in 4.1 says to retarget a stacked PR to `main` before merging it. Since the protection of `main` (D1) the merge is blocked without an approval, and new commits dismiss the earlier one |
| Q5 | Contributor guidelines | E | Done | Section 3.1, enforced in part by Checkstyle and SpotBugs ([checkstyle.xml](../config/checkstyle.xml)) |
| Q6 | Container image scanning or added security testing | V | Done | SCRUM-27: the `images` job of the [CI workflow](../.github/workflows/ci.yml) scans the platform and simulator images with Trivy, operating system packages included, before they are published, and fails on HIGH or CRITICAL with a fix; the runtime base image `eclipse-temurin:21-jre` had none on 2026-12-08 (3.4) |
| D1 | Feature branches, protected main, merge by pull request | E | Done | One branch per Jira item and merge by pull request ([PRs](https://github.com/OmniCampus/OmniCampus/pulls?q=is%3Apr)). `main` is protected since the repository became public (rules in 4.1): one approval, no direct or force push for anyone including administrators, the `CI result` check green on a branch up to date with `main`, and both merge commits and squash merges allowed |
| D2 | CI with quality gate, badge and failure notification | E | Done | [CI workflow](../.github/workflows/ci.yml) on every push to `main` and every PR update, with the frontend, backend, simulator and images jobs as separate checks and `CI result` aggregating them: unit, integration and BDD tests, Checkstyle, SpotBugs, JaCoCo, SonarQube Cloud gate; badge in the [README](../README.md); failures notified by GitHub to the author and summarised in the run (4.2) |
| D3 | Infrastructure as code | E | Done | [docker-compose.yml](../docker-compose.yml) with `db`, `app` (demo profile with the simulator's fleet), `mqtt` (Eclipse Mosquitto with a health check) and `simulator`; the production override [docker-compose.prod.yml](../docker-compose.prod.yml) (published images, secrets from the environment, database and broker off the network); multi-stage [Dockerfile](../Dockerfile) and [simulator/Dockerfile](../simulator/Dockerfile) (4.2) |
| D4 | Continuous delivery with representative data | E | Done | `images`, `publish` and `deploy` jobs of the [CI workflow](../.github/workflows/ci.yml): images built and scanned on every pull request and main, the commit tag pushed on a push to `main`, the `main` tag moved only after `CI result` passed, and a deploy job on the course VM that checks the health, the web page, a login and the terminals, and goes back to the last good version if one fails ([scripts/deploy.sh](../scripts/deploy.sh)) (4.2). On since 2026-12-14 (first deployment: [run 49326636205](https://github.com/OmniCampus/OmniCampus/actions/runs/49326636205)); the 14 deployments up to the `iter4` tag and 38 deployments on `main` through 2026-12-21 (latest: [run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233)) passed. The application is at <http://deti-tqs-07.ua.pt/>. The `demo` profile loads the simulator's fleet, with every bike type and four plan bikes, one account per role ([DemoAccountsSeeder](../src/main/java/pt/ua/tqs/omnicampus/config/DemoAccountsSeeder.java)) and, from SCRUM-24, their activity through the application services: a plan, a waiting-list request and a ticket on the technician's work list ([DemoActivitySeeder](../src/main/java/pt/ua/tqs/omnicampus/config/DemoActivitySeeder.java)). |
| D5 | Separate staging and production | V | Not adopted | The team has one VM, so it runs one environment. Each version is tested in CI on the same containers, checked after the deployment and rolled back if a check fails (4.2) |
| D6 | Observability with SLO alerts | V | Done | Spring Boot Actuator and Micrometer expose `/actuator/health` and `/actuator/prometheus`; the production stack on the VM runs Prometheus, which scrapes the platform every 15 s, and the blackbox exporter, which probes `/actuator/health` every 30 s (SLO7), and Grafana serves the *OmniCampus SLOs* dashboard and alert rules at `/grafana/` (4.3, [deployment.md](deployment.md)) |
| AI1 | Team AI policy and declaration of AI use | E | Done | Policy in 6.1; declaration in 6.2, with the tools, uses and checks of the four members. Every pull request also carries one `ai:*` label and says which tool did what (4.1) |
| AI2 | Versioned agent instructions | E | Done | [AGENTS.md](../AGENTS.md): project, build commands, code and test rules, definition of done, Git conventions and hard limits; kept consistent with this manual in the same pull request (6.3) |
| AI3 | AI-assisted code review | E | Done | Process in 3.2. The pull requests of SCRUM-64 to SCRUM-71 and SCRUM-41 were reviewed with Claude Code's code review before the human review, and their authors answered the findings with commits named after them (e.g. *SCRUM-65 address review findings on login*). Findings recorded with their decision in the pull request: [#30](https://github.com/OmniCampus/OmniCampus/pull/30), [#57](https://github.com/OmniCampus/OmniCampus/pull/57), [#59](https://github.com/OmniCampus/OmniCampus/pull/59), [#60](https://github.com/OmniCampus/OmniCampus/pull/60). All the findings found, with category, decision and evidence, are in [ai-review-findings.csv](qa/ai/ai-review-findings.csv). The 14 findings of the review of #12 were answered in [#127](https://github.com/OmniCampus/OmniCampus/pull/127), with one still open. The tables of #54, #55, #56 and #58, filled in after the merge, were confirmed by their author on 2026-12-22, who also decided the 10 findings of #54, #56 and the second round of #60 that had no decision ([corrections](qa/ai/ai-contribution-data.md#to-correct-before-closing-ai3)) |
| AI4 | Specification-driven generation (≥ 2 stories) | E | Done | OpenSpec 2 set up in the repository ([`openspec/config.yaml`](../openspec/config.yaml), with the project context and the rules of this manual). Two stories generated from their validated OpenSpec changes in I2, SCRUM-81 (task SCRUM-14) and SCRUM-45, archived with their specs in [`openspec/specs`](../openspec/specs/) (6.4) |
| AI5 | Critical analysis of AI's contribution | E | Done | Analysis in 6.6, from the labels, review findings, review rounds and CI runs of the 86 merged pull requests ([data](qa/ai/ai-contribution-data.md)), with what the team would do differently |
| AI6 | Coordination of several agents | V | Not adopted | Not a practice of the team: as a rule each member worked with one agent on their own branch, and the work came together through pull requests, CI and human review. One exception, the subagents of [#121](https://github.com/OmniCampus/OmniCampus/pull/121) (6.3) |
| AI7 | Agents in the CI pipeline | V | Not adopted | No workflow calls an AI service: the checks that block a merge give the same answer on every run, and AI reviews are started by a member, who answers for them (6.5) |

---

## 2 Project management

### 2.1 Assigned roles

Every member develops. The roles follow the guidelines (section 6.1) and are also listed in the [README](../README.md).

| Role | Team member | Main QA responsibilities in this manual |
|---|---|---|
| Team Coordinator | João Silva | Fair distribution of the sprint items; runs the mid-iteration sync |
| Product Owner | David Cálix | Owns the backlog and the acceptance criteria; accepts or rejects each story at the review |
| QA Engineer | Gabriel Riquito | Owns this manual and the compliance table; sets up Xray and the quality tools; checks every iteration that the agreed practices and AI rules are followed; maintains `AGENTS.md` |
| DevOps Master | Afonso Santos | Owns the repository settings, pipelines, containers, the VM and the database; tags each iteration |
| Developer | David Cálix, João Silva, Gabriel Riquito, Afonso Santos | Implements and tests stories, reviews the others' pull requests |

### 2.2 Backlog grooming and progress monitoring

The team works in **one-week iterations** that start on Tuesday with the checkpoint in the Práticas class; each iteration is one Jira sprint (*SCRUM Sprint n*). All work is tracked in the Jira project [SCRUM](https://omni-campus.atlassian.net/browse/SCRUM).

| When | What | Who |
|---|---|---|
| Tuesday, checkpoint | **Review**: demo of the stories done in the iteration; the Product Owner accepts or rejects each one against its acceptance criteria. **Retrospective**: one thing to keep and one to change. The QA Engineer updates the compliance table (section 1); the DevOps Master regenerates the PDFs of both reports in `docs/` and tags `main` (`iter1`, `iter2`, …). | All |
| Tuesday, after the checkpoint | **Planning**: the team takes the next stories from the top of the backlog, by priority (Must first) and against the measured velocity; each item gets an owner; the sprint is started in Jira. | All, led by the Product Owner |
| Mid-iteration | **Sync and grooming**: progress against the burndown, blockers, and refinement of the stories for the next iteration (acceptance criteria, business rules, estimates). | All, about 15 minutes, online |

- **Backlog.** Epics group the stories by product area. Every story has the form "As a … I want … so that …", story points, a priority (Must, Should, Could), the business rules it implements (one Jira label per rule) and acceptance criteria. The backlog is kept in Jira and documented in [requirements/epics-and-user-stories.md](requirements/epics-and-user-stories.md); when the two differ, Jira is the reference and the document is updated in the same week.
- **Definition of ready.** A story enters a sprint only if it has its acceptance criteria (Gherkin scenarios for Must stories), its business rules with their values, an estimate of 8 points or less, and no open question for the Product Owner.
- **Estimation.** Story points on the Fibonacci scale (1, 2, 3, 5, 8), agreed by the whole team in planning; a story above 8 points is split.
- **Tasks that are not stories** (for example, setting up Xray or the quality gate: SCRUM-16, SCRUM-17) are Jira tasks in the sprint, without story points, so the velocity counts only stories. They follow the same branch and pull request rules.
- **Acceptance.** A story is moved to *Done* only by the Product Owner, after checking it against its acceptance criteria and the definition of done (4.1). A rejected story goes back to *In Progress* with a comment saying which criterion failed.
- **Jira and Git.** The GitHub for Jira app links the repository to the project, so the branches, commits and pull requests whose name contains a Jira key appear in the development panel of that item. This is why the key is mandatory in branch names, commits and PR titles (4.1).
- **Progress.** The [SCRUM board](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1) shows the status of every item (To Do, In Progress, In Review, Done). The [Burndown chart](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1/reports/burndown-chart) is checked at the mid-iteration sync and the [Velocity chart](https://omni-campus.atlassian.net/jira/software/projects/SCRUM/boards/1/reports/velocity-chart) at each planning; a velocity below the plan moves *Should* and *Could* stories to a later iteration (Product Specification 2.3).

### 2.3 Requirements coverage tracking

Xray (Jira Cloud) is set up in I2 (SCRUM-17) and holds the traceability between stories and tests.

- **Issue types.** Stories are the requirements. Each Gherkin scenario of a story is an Xray *Test* of type Cucumber, linked to the story with the *tests* link. Unit and integration tests that verify a business rule of a story are linked to it as Generic tests (see below). **Each iteration has its own *Test Plan***: the QA Engineer creates it at the start of the iteration and sets its key in the `XRAY_TEST_PLAN_KEY` repository variable, so the scope of the evidence is one sprint and no Jira state lives in the code. Each import of CI results creates a *Test Execution* in that plan.
- **The repository is the source of the scenarios.** The `.feature` files in `src/test/resources` are the master copy. A feature is tagged with its story key (`@SCRUM-45`) and each scenario with the key of its Xray Test once that Test exists. A scenario changed in Git is changed in Xray by importing the feature, never edited only in Jira.
- **CI results reach Xray.** From I3, the CI run on `main` writes a Cucumber JSON report and the Failsafe JUnit XML reports, authenticates to the Xray Cloud API (`/api/v2/authenticate`, with the client id and secret kept as GitHub secrets) and imports them (`/api/v2/import/execution/cucumber` and `/api/v2/import/execution/junit`) into a Test Execution of the current Test Plan, whose key is the `XRAY_TEST_PLAN_KEY` repository variable. A Cucumber result reaches its Test through the Test key in the scenario tags, so a scenario whose tag is missing is reported as unmatched by the import. The scenarios themselves are created once from the `.feature` files by the manual `import_features` run of the workflow, never by a push. Pull request runs are not imported, so Xray reflects `main` only. *Future improvement (not adopted in the MVP):* annotating the JUnit tests that verify a story with `@Requirement("SCRUM-45")` through the Xray JUnit extensions, so those tests cover the story instead of appearing as unattached Generic tests.
- **Coverage review.** At each checkpoint the QA Engineer opens the [Xray Traceability Report](https://omni-campus.atlassian.net/jira/apps/aabc368e-39d3-4780-bac0-728244d7a25c/58706501-3c1b-43b8-8ef3-ed808cc0378f/traceability-report-page?project.key=SCRUM&project.id=10000&ac.reportId=6b1f5d8387fd229c33c4ac67) of the iteration's stories. Every story in the sprint must be *covered* and *OK*; a story without tests, or with a failing test, cannot be accepted, and any exception is commented on the story.

---

## 3 Code quality management

### 3.1 Guidelines for contributors

These are the key choices; anything not covered here follows the [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html), except for indentation (4 spaces) and line length (140 characters). The same rules are given to AI agents in `AGENTS.md` (6.3); a change to this section changes `AGENTS.md` in the same pull request.

**Build and run**

| Command | What it does |
|---|---|
| `mvn test` | Unit tests only (Surefire, `*Test`); fast, no Docker |
| `mvn verify` | Unit, integration and Cucumber tests (Failsafe, `*IT`); needs Docker for Testcontainers |
| `mvn verify -Pe2e` | Only the browser journeys and accessibility checks (Playwright), after building the SPA. Run it when a pull request changes a page |
| `mvn verify -Pquality` | As in CI: unit, integration and Cucumber tests plus Checkstyle, SpotBugs and the JaCoCo coverage check. Run it before asking for review |
| `cd frontend && npm ci --ignore-scripts && npm run build` | Type-checks (`tsc`, strict mode) and builds the SPA into `target/classes/static` |
| `docker compose up --build` | Runs the platform and PostgreSQL locally on port 8080 |

**Java and Spring**

- Java 21 and Spring Boot 4. Check APIs against the Spring Boot 4 documentation: several starters and test annotations changed packages or names from Spring Boot 3 (for example, `spring-boot-starter-webmvc` and `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`).
- **Structure.** The target is one package per module (`identity`, `fleet`, `reservations`, `plans`, `payments`, `maintenance`, `policy`, `analytics`), each with `api` (controllers, DTOs), `application` (services), `domain` (entities and rules, no Spring) and `infrastructure` (repositories, adapters). The skeleton is organised by layer; code moves to the module packages as the first story of each module lands, not in a separate refactoring. A module uses another only through its service interface or domain events, never through its repositories.
- **Thin controllers.** Controllers validate the input DTO and call one service method. Business rules live in the domain or application layer, where they are unit-tested.
- **Errors.** Services throw a domain exception (for example, `BikeNotAvailableException`) or, until the module packages are in place, a `ResponseStatusException` with the HTTP status; one `@RestControllerAdvice` (`ApiExceptionHandler`) renders them as Problem Details (RFC 9457). New code prefers domain exceptions, and the existing `ResponseStatusException` calls move to them when their module package is created. Controllers do not build error responses. Business messages match the wording of the acceptance criteria (for example, "maximum duration exceeded").
- **Dependencies by constructor**, into `private final` fields; no field injection in production code.
- **DTOs are records** with Bean Validation annotations (`@NotBlank`, `@Email`, …); entities are never returned by the API.
- **Time comes from an injected `java.time.Clock`.** Business code never calls `Instant.now()`, `LocalDate.now()` or similar directly, so the time-based rules can be tested with a fixed clock.
- **Rule values come from the `policy` module** (BR-33), never from constants in the code.
- **Money** is `BigDecimal` in EUR with two decimal places, never `double`.
- **Persistence.** Schema changes only through a new Flyway migration `V<n>__<description>.sql`; a merged migration is never edited. Demo data goes in a separate seed profile, never in the versioned migrations. Hibernate validates the schema (`ddl-auto: validate`).
- **Secrets and personal data** never appear in code, tests, configuration or logs. Secrets come from environment variables. The JWT secret and database password in `application.yml` and `docker-compose.yml` are development defaults and are overridden from the environment in every deployed environment.
- **Enforced by the build** (`quality` profile, [checkstyle.xml](../config/checkstyle.xml)): no wildcard or unused imports, braces on every block, one statement per line, no empty blocks, `default` in every `switch`, no fall-through, `equals` with `hashCode`, methods of at most 80 lines, at most 10 parameters. SpotBugs at maximum effort and medium threshold; the only excluded pattern is `EI_EXPOSE_REP`/`EI_EXPOSE_REP2`, for the reason given in [spotbugs-exclude.xml](../config/spotbugs-exclude.xml). A new exclusion needs a comment with its reason and the reviewer's agreement.

**Tests**

- Unit tests end in `Test`, integration and Cucumber suites end in `IT`: the suffix decides whether Surefire or Failsafe runs a test.
- Each test checks one behaviour, has a `@DisplayName` that states it, and follows *given, when, then*. Assertions use AssertJ; collaborators are mocked with Mockito only at port or module boundaries.
- Rule tables become parameterized tests (`@ParameterizedTest` with `@CsvSource`), with the boundary values of the rule.
- Integration tests share one PostgreSQL container per test run ([PostgresTestContainer](../src/test/java/pt/ua/tqs/omnicampus/integration/PostgresTestContainer.java)), so data persists between test classes: each test creates its own data with unique values (for example, a unique email) and never depends on the order of tests.
- Test data is synthetic, with the `uvs.example` domain.

**Frontend**

- React 18 with TypeScript in strict mode; `npm run lint` must pass. Components are function components with hooks. All API calls go through one module that adds the token and handles Problem Details errors.
- Interactive elements are reachable by keyboard and have accessible names (3.4).

**Commits and pull requests**

- Commit messages start with the Jira key, followed by an imperative description in lower case: `SCRUM-45 reject reservations longer than the maximum`.
- Small pull requests (as a guide, under 400 changed lines without generated files); a bigger story is split in Jira first.

### 3.2 Code review practice

Every pull request to `main` needs **one approval from a team member other than the author** before it can be merged. Agents never approve or merge.

1. The author opens the pull request as a *draft* as soon as the branch is pushed, so that CI runs on every push (4.2). When the change is complete and CI is green, the author marks it *ready for review*, fills in the [PR template](../.github/pull_request_template.md), adds the AI label (4.1) and assigns a reviewer, rotating so that everyone reviews everyone.
2. The **AI reviewer** reviews the diff before the human review. The team used coding agents (Claude Code and OpenCode) for these pre-reviews against the guidelines and acceptance criteria rather than a hosted bot (6.2, AI3). It checks correctness, error handling, security and readability. Its findings are suggestions only.
3. The **human reviewer** reads the diff, the tests and the AI findings, and decides on each AI finding: *accepted* (the author fixes it) or *rejected* (with a one-line reason). The decisions go in the *AI review findings* table of the PR description, one line per finding; this table is the data for AI3 and AI5.
4. The author answers every comment with a new commit or a reply; the reviewer resolves the conversation. New commits dismiss the earlier approval.
5. The reviewer approves when the checklist below is satisfied. Reviews are done within one working day of the request.

**Review checklist** (also in the PR template)

- The change does what the story asks, and only that; the business rules are enforced in the domain or application layer, not in the controller or the UI.
- Every acceptance scenario of the story is automated, and the tests fail if the rule is broken (the reviewer may break the rule locally to check).
- New endpoints have tests for the allowed roles, a forbidden role (403) and an anonymous request (401); endpoints with user-owned data also test that another user gets 403 (BR-02).
- Names, structure and style follow the contributor guidelines (3.1); no dead or commented-out code.
- Errors are handled and reported in a consistent way (Problem Details).
- No secrets, credentials or personal data in code, tests or logs.
- Database changes are made through a new Flyway migration, never by editing an old one.
- New dependencies are needed, maintained and free of known vulnerabilities.
- `AGENTS.md` and this manual are updated if the change alters a practice.
- The reviewer can explain the code; anything they cannot explain is questioned.

### 3.3 Static analysis and quality gates

Static analysis runs at two levels on every CI run: the Maven `quality` profile, which a developer also runs locally, and SonarQube Cloud, which holds the dashboard and the quality gate on new code.

**Maven `quality` profile** ([pom.xml](../pom.xml)), run by `mvn verify -Pquality`. Each check fails the build:

| Tool | Configuration | Fails the build when |
|---|---|---|
| Checkstyle 3.6.0 (plugin) | [config/checkstyle.xml](../config/checkstyle.xml), main and test sources | Any violation at warning level or above |
| SpotBugs 4.10.5.0 | Effort `Max`, threshold `Medium`, [exclusion filter](../config/spotbugs-exclude.xml) | Any bug of medium confidence or above |
| JaCoCo 0.8.16 | Unit, integration and Cucumber tests together | Overall line coverage < 80 % or branch coverage < 70 % |

**SonarQube Cloud** (organization `omnicampus`, project `OmniCampus_OmniCampus`, [dashboard](https://sonarcloud.io/dashboard?id=OmniCampus_OmniCampus)). The scanner runs in CI after the build, with the JaCoCo XML report and the Surefire and Failsafe reports ([sonar-project.properties](../sonar-project.properties), mirrored in the POM). Java is analysed with the *Sonar way* quality profile; the built SPA and the `frontend/` sources are excluded (the frontend is type-checked by `tsc` in strict mode). A pull request is analysed as a pull request, so its new code is exactly its diff; the SonarQube Cloud bot comments the result on the PR ([example on PR #2](https://github.com/OmniCampus/OmniCampus/pull/2)).

The project uses the built-in **Sonar way** quality gate, whose conditions apply to new code:

| Condition on new code | Threshold | Rationale |
|---|---|---|
| Coverage | ≥ 80 % | The product is dense in business rules (BR-01 to BR-34); untested new code is where rules break. 80 % leaves room for configuration and glue code |
| Duplicated lines | ≤ 3 % | Duplicated rule logic drifts apart; one place per rule |
| Reliability rating | A (no new bug) | A known bug is never merged |
| Security rating | A (no new vulnerability) | A known vulnerability is never merged |
| Maintainability rating | A | Technical debt in new code stays below 5 % of its development cost |
| Security hotspots reviewed | 100 % | Every security-sensitive change gets an explicit human decision (3.4) |

On pull requests with fewer than 20 new lines, SonarQube Cloud ignores the coverage and duplication conditions, so very small fixes are not blocked by them. The **overall** level is covered by the JaCoCo check of the `quality` profile (80 % line, 70 % branch on all code): the gate keeps new code clean, and the JaCoCo check keeps the whole code base from drifting below the floor. Branch coverage has a lower floor because some branches are defensive and hard to reach without artificial tests.

**CodeQL** runs as a separate `codeql` job of the CI workflow on every pull request and push to `main`, with one analysis for the Java/Kotlin code of the platform and the simulator and one for the TypeScript/JavaScript of the SPA. It uploads the results as SARIF to GitHub code scanning, where findings appear in the repository's Security tab; the job fails if the analysis or upload fails, and it is part of the required `CI result` check. Alerts are triaged by the QA Engineer from the Security tab, as for Dependabot (3.4).

**The gate blocks.** `sonar.qualitygate.wait=true` makes the scanner wait for the gate and fail the CI job when the gate fails. When it fails, the next step of the job reads the failed conditions and the open issues from the SonarQube Cloud API and writes them to the run log and summary, so the author sees the reason without opening the dashboard. Evidence, on [PR #2](https://github.com/OmniCampus/OmniCampus/pull/2):

1. [Run 44205935481](https://github.com/OmniCampus/OmniCampus/actions/runs/44205935481) failed with `QUALITY GATE STATUS: FAILED`. The summary listed `new_security_rating: 3 (required 1)`, caused by the vulnerability `githubactions:S6505` in `.github/workflows/ci.yml` (`npm ci` without `--ignore-scripts`).
2. Commit [a9b79b3](https://github.com/OmniCampus/OmniCampus/commit/a9b79b31b2b260fcaf08050ef0bdc042ed31cefb) (`SCRUM-16 install the frontend without lifecycle scripts in CI`) fixed it.
3. [Run 44206982729](https://github.com/OmniCampus/OmniCampus/actions/runs/44206982729) passed, and the bot reported *Quality Gate passed*.

The failed job turns the pull request check red. Since `main` is protected (4.1), the red check **blocks the merge**: the `CI result` check is required and fails when any job did not succeed, so a pull request with a red check can no longer be merged by mistake.

### 3.4 Other rules in code inspection

#### Security

- **Code.** SonarQube Cloud reports vulnerabilities and security hotspots. New vulnerabilities fail the gate. A new hotspot also fails the gate until a reviewer marks it in SonarQube Cloud as *Safe* (with the reason) or *To fix*. For example, disabling CSRF protection is safe in this API only because it is stateless and authenticated by bearer tokens; that reason is what the reviewer records.
- **Dependencies (Q3).** On every CI build, a Trivy scan of the repository (`trivy fs`, which reads `pom.xml`, `simulator/pom.xml` and `frontend/package-lock.json`) fails the build on a HIGH or CRITICAL vulnerability that has a fixed version, and writes its report to the run summary. It runs after the Maven builds, with `--offline-scan`, so the POMs are resolved from the local Maven cache: Maven Central rate-limits Trivy's own requests. Dependabot opens weekly version updates for Maven (platform and simulator), npm, Docker base images and GitHub Actions ([dependabot.yml](../.github/dependabot.yml)), grouping minor and patch updates per ecosystem; its alerts and security updates are enabled by the DevOps Master in the repository settings. Each update goes through CI and a human review like any other pull request.
- **Who and when.** The QA Engineer triages the alerts every week. CRITICAL and HIGH are fixed before the next merge to `main`; MEDIUM within the iteration; LOW at the team's discretion. A finding accepted as a risk (for example, not exploitable in our use) is dismissed with a written reason, in Dependabot or in [.trivyignore](../.trivyignore) (the reason, who accepted it and a review date above each id), through a reviewed pull request.
- **Supply chain.** Packages are installed from the lock file without lifecycle scripts (`npm ci --ignore-scripts`), as in CI; GitHub Actions are pinned to a major version. Security tools are not taken from third-party actions: the Trivy binary is installed from its official release, with a pinned version and a verified checksum. A dependency suggested by an AI assistant is checked to exist, to be maintained and to have a compatible licence before it is added.
- **Secrets.** Secrets live only in GitHub secrets (`SONAR_TOKEN`, the Xray credentials, and the database, JWT, demo and Stripe test passwords of the deployment) and in the environment of the VM. A secret committed by mistake is revoked at once, not only removed from the history.
- **Security tests.** Every endpoint has authorization tests: anonymous request, a forbidden role and an allowed role (as in `testRbacEnforcement` of [CampusApiIT](../src/test/java/pt/ua/tqs/omnicampus/integration/CampusApiIT.java)), plus a test that an end user cannot read another user's data (BR-02).
- **Containers (Q6).** The `images` job scans only our own two images, the platform and the simulator (`trivy image`, operating system packages and the jars inside), before they are published, and fails on a HIGH or CRITICAL vulnerability with a fix; the third-party observability images (nginx, Prometheus, blackbox exporter and Grafana) are not scanned. The report goes to the run summary and accepted risks to `.trivyignore`, as for the dependencies.

#### Accessibility

The Product Specification (4.2) requires a web UI usable with a keyboard and a screen reader, with a list view equivalent to the map. Rules for the frontend: semantic HTML elements before ARIA; every input has a label; every interactive element is reachable and operable by keyboard, with a visible focus; text contrast at least 4.5:1 (WCAG 2.1 AA); information is never given by colour alone (empty and full terminals also have a text label). The Playwright tests check the core flows with the keyboard. Automated checks (T8): axe-core runs inside the Playwright suite on each core page ([AccessibilityIT](../src/test/java/pt/ua/tqs/omnicampus/e2e/AccessibilityIT.java)) against WCAG 2.1 A and AA, and the end-to-end run (5.3) fails on a serious or critical violation; minor and moderate ones are left to the review. On every build, the frontend CI job runs Lighthouse (desktop preset) against the login page, failing below 95 for accessibility, 90 for best practices or 80 for SEO; performance is reported in the run summary without a gate because its score varies from run to run on shared runners, and the JSON report is kept as a `lighthouse-login-report` artifact.

#### Compliance with data protection (GDPR)

OmniCampus processes personal data of students and staff, and priority claims (reduced mobility, social support grant) are sensitive. The rules are: priority claims are visible only to the user and the client manager, and other roles see only the resulting tier (BR-03), with an integration test per role; the API never returns more personal data than the screen needs; logs contain user ids, never emails, names or claims; all test, demo and seed data is synthetic; no personal data is ever given to an AI service (6.1).

---

## 4 Continuous delivery pipeline (CI/CD) and observability

### 4.1 Development workflow

#### Coding workflow

The team follows **GitHub flow**: `main` always builds and is always deployable; all work happens in short-lived branches, one per Jira item, merged through pull requests.

```mermaid
flowchart TB
    A["Jira item in the sprint<br/>To Do"] --> B["Branch from main<br/>SCRUM-45-reserve-bike<br/>Jira: In Progress"]
    B --> C["Commit and push<br/>SCRUM-45 add reservation rules"]
    C --> D["Draft pull request<br/>CI on every push"]
    D --> E["Ready for review<br/>Jira: In Review"]
    E --> F["AI review<br/>then human review"]
    F -->|changes requested| C
    F -->|"approved, CI green,<br/>quality gate passed"| G["Merge commit to main<br/>branch deleted"]
    G --> H["Deployed from main<br/>Product Owner accepts<br/>Jira: Done"]
```

1. **Pick an item.** Take a story or task from the current sprint, assign it to yourself and move it to *In Progress*. Read its acceptance criteria and business rules first; ask the Product Owner if anything is unclear.
2. **Create a branch from an up-to-date `main`,** named with the Jira key and a short description: `SCRUM-45-reserve-bike`. One branch per Jira item; a story too big for one branch is split in Jira first. Bugs are Jira items too, and follow the same flow.
3. **Commit often.** Every commit message starts with the Jira key: `SCRUM-45 reject reservations longer than the maximum`. The key in branch names, commits and PR titles is what shows the development activity in Jira (PM3).
4. **Open a draft pull request at the first push,** to `main`, titled with the key and the item name (`SCRUM-45 Reserve a bike for a period`). The item's key must be in the branch name: the GitHub for Jira app moves an item to Done when a merged pull request's source branch contains its key, while keys only named in the commits, title or body are linked in the development panel without a transition. CI runs on every push to a branch with an open pull request (4.2); fix a red build before asking for review.
5. **Ask for review.** Fill in the [PR template](../.github/pull_request_template.md), add one AI label, mark the PR *ready for review*, assign a reviewer and move the item to *In Review*.
6. **Review** as described in 3.2: AI review first, then the human reviewer decides. The author addresses the comments with new commits on the same branch.
7. **Merge.** When the PR is approved, all conversations are resolved, CI is green and the quality gate passes, the author merges it with a merge commit. A PR stacked on another one is retargeted to `main` once the one below is merged, and only then merged itself; merging it into the branch below would leave its changes out of `main`. The merge keeps the commits of the branch and the PR title as the merge subject, so `git log --first-parent main` still shows one commit per item, each with its Jira key. The branch is deleted.
8. **Done.** After the merge is deployed, the Product Owner checks the story against its acceptance criteria and moves it to *Done*, or back to *In Progress* with a comment. Until continuous delivery is in place (I3), the check is made on the `main` build run locally with Docker Compose.

**Repository settings** (set by the DevOps Master):

- Protection of `main`: direct pushes and force pushes are blocked, for everyone including administrators; a pull request is required, with at least 1 approval; new commits dismiss earlier approvals; the `CI result` check of the CI workflow (which fails when any job did not succeed) must pass and the branch must be up to date with `main`; all conversations must be resolved.
- Merge commits and squash merges are both allowed, and head branches are deleted automatically after the merge.

*Current state.* The repository is public, so GitHub applies the protection without the paid plan that a private repository would need: the rules above are active on `main` since 2026-12-13, and the merge settings allow both merge commits and squash merges, deleting the head branch after the merge. The merge commits of [PR #2](https://github.com/OmniCampus/OmniCampus/pull/2) and [PR #3](https://github.com/OmniCampus/OmniCampus/pull/3) predate it. A change that renames or splits a CI job updates the required check in the same step, because GitHub keeps waiting for a check whose name no longer runs and then no pull request can be merged.

**Jira board columns:** To Do → In Progress → In Review → Done. The *In Review* column is added to the board so that open pull requests are visible.

**Iteration tags.** At the end of each iteration the DevOps Master tags `main` as `iter1`, `iter2`, … (and `final_v1` for the release), after the PDFs of both reports are regenerated in `docs/`. Evidence: [`iter1`](https://github.com/OmniCampus/OmniCampus/tree/iter1).

**AI in the workflow.** AI assistants can be used at every step above, within the team policy (6.1). The rules that apply to the workflow are:

- the author is accountable for every line in the pull request, whoever or whatever wrote it, and must be able to explain it at a checkpoint;
- every pull request carries exactly one label: `ai:none`, `ai:assisted` (AI suggested parts, a human wrote or rewrote the change) or `ai:generated` (an agent produced most of the change). These labels are the data for the AI analysis (AI5);
- for specification-driven stories (AI4), the Gherkin scenarios of the story are given to the agent, the agent works on the story's branch and opens the pull request, and CI and the human review decide as for any other pull request (6.4);
- agents never approve or merge pull requests, never push to `main`, and never receive secrets or personal data.

#### Definition of done

A user story is done when all of the following hold:

1. **Acceptance criteria met.** Every Gherkin scenario of the story is automated with Cucumber against the REST API and passes; checklist criteria are covered by tests at the appropriate level.
2. **Business rules tested.** Each business rule the story implements has unit tests on the domain or application logic, including the boundary values of the rule (for example, battery at 19 %, 20 % and 21 % for BR-04).
3. **Integration tested.** New persistence, REST endpoints and adapters (MQTT, payments) have integration tests (Testcontainers), run in CI separately from the unit tests. New endpoints have authorization tests (401, 403 and the allowed roles).
4. **Quality gate passed.** CI is green: Checkstyle, SpotBugs and the JaCoCo floor pass, and the SonarQube Cloud gate on new code passes (coverage, no new bugs or vulnerabilities, security hotspots reviewed).
5. **Reviewed.** The pull request was approved by another member, and the decisions on the AI review findings are recorded in it.
6. **Documented.** API changes are visible in the OpenAPI description (Swagger UI): each controller has a `@Tag` described in `OpenApiConfig` and each endpoint an `@Operation` summary, which `OpenApiDocsIT` checks for every `/api` endpoint. The reports are updated if the change affects requirements, architecture or practices.
7. **Traced.** The tests are linked to the story in Xray, and the story's Jira key appears in the branch, the commits and the pull request.
8. **Delivered and accepted.** The change is merged to `main`, deployed, and accepted by the Product Owner.

Some stories need more:

- **End-to-end tests** (Playwright) for the stories of the core user flows: finding a bike, reserving, starting and ending a ride, subscribing to a plan, paying a fine. The journeys run in their own workflow, not on every build (5.3); the author runs them before asking for review when a page changes; a flow gets its journey when the SPA has its page.
- **Load tests** (k6) for the stories behind an SLO (SLO1 to SLO4: SCRUM-41, SCRUM-42, SCRUM-45); the story is done when its k6 thresholds pass against the deployed application (5.4).
- **Contract tests** for the stories that change a message or payload exchanged with the simulator or the payment sandbox (5.2).

A task is done when its own acceptance criteria in Jira are met, it went through a reviewed pull request (if it changes the repository), and the evidence is linked in this manual when the task implements a practice.

### 4.2 CI/CD pipeline and tools

#### Continuous integration

The pipeline is one GitHub Actions workflow, [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) ([runs](https://github.com/OmniCampus/OmniCampus/actions/workflows/ci.yml)). Its `frontend`, `backend`, `codeql` and `simulator` jobs are separate: `simulator` runs beside them, and `backend` waits for the SPA artifact that `frontend` builds, because its tests check that the files of the SPA are served. The `images` job builds and scans the containers beside them, and `result` aggregates every check. `publish` and `deploy` deliver (below). A separate `xray-features` job, started by hand (`import_features`), creates the Xray Tests from the `.feature` files once (2.3).

**Triggers.** Every push to `main` (and `master`), and every pull request event (opened, pushed to, reopened). A push to a branch without a pull request does not start CI, which is why the pull request is opened as a draft at the first push (4.1). A newer push to the same pull request cancels the run in progress; a run on `main` is never cancelled, so its Xray import and deploy finish.

| Job | Step | Tools and configuration | Fails the job when |
|---|---|---|---|
| frontend | Checkout | `actions/checkout@v4` | — |
| frontend | Set up Node 22 | Node 22 with npm cache | — |
| frontend | Test and build SPA | `npm ci --ignore-scripts`, `npm run test` (Vitest component tests, e.g. [MapPage.test.tsx](../frontend/src/MapPage.test.tsx)) and `npm run build` (`tsc` strict type-check, then Vite) | A component test fails, or a type or build error |
| frontend | Upload the built SPA | `actions/upload-artifact`, kept one day | The SPA was not built |
| frontend | Lighthouse audit of the login page | Lighthouse 13.8.0 (desktop preset) against the built SPA served by `vite preview`; fails below 95 for accessibility, 90 for best practices or 80 for SEO, and reports performance in the run summary (3.4); the JSON report is kept as an artifact | A gated score is below its threshold, or the audit fails |
| frontend | Upload the Lighthouse report | `actions/upload-artifact`, kept 14 days, also when the job fails | — |
| codeql | Analyze Java/Kotlin and TypeScript/JavaScript | `github/codeql-action`, one matrix entry per language on every pull request and push to `main`; the backend and simulator are compiled and the SARIF is uploaded to GitHub code scanning (3.3) | The build or analysis fails, or the SARIF upload fails |
| backend | Checkout | `actions/checkout@v4`, full history (`fetch-depth: 0`) so that SonarQube Cloud attributes new code correctly | — |
| backend | Set up JDK 21 | Temurin JDK 21 with Maven cache | — |
| backend | Download the built SPA | `actions/download-artifact` into `target/classes/static`, where the Spring Boot tests serve it | The artifact is missing |
| backend | Quality gate (tests, Checkstyle, SpotBugs, JaCoCo) | `mvn -B verify -Pquality`: Surefire unit tests, Failsafe integration and Cucumber tests with Testcontainers (Docker on the runner), then the three checks of 3.3 | A test fails, a style or bug check fails, or coverage is below the floor |
| backend | Dependency vulnerability scan | Trivy, installed from its release with a pinned version and a verified checksum, scans the platform, simulator and SPA dependencies (3.4); the report goes to the run summary | A HIGH or CRITICAL vulnerability with a fixed version, not accepted in `.trivyignore` |
| backend | SonarQube Cloud analysis and blocking quality gate | `sonar-maven-plugin` with `SONAR_TOKEN`, waits for the gate (timeout 300 s); skipped for fork and Dependabot pull requests, which have no token | `SONAR_TOKEN` missing, or the gate fails |
| backend | Report failing quality gate conditions | Only on failure: reads the failed conditions and the open issues from the SonarQube Cloud API into the log and the run summary | — |
| backend | Upload coverage report | JaCoCo HTML and XML report as the `jacoco-report` artifact, also when the job fails | — |
| backend | Publish coverage to job summary | Line coverage written to the run summary | — |
| backend | Import the results into Xray | Only on a push to `main` with the Xray secrets and `XRAY_TEST_PLAN_KEY` set: the Cucumber JSON and the Failsafe XML as Test Executions of the iteration's Test Plan (2.3); skipped with a notice otherwise | Never fails the job (`continue-on-error`), so an Xray outage does not turn `main` red |
| simulator | Set up JDK 21 | Temurin JDK 21 with the simulator's Maven cache | — |
| simulator | Fleet simulator (tests, Checkstyle, SpotBugs, JaCoCo) | `mvn -B -f simulator/pom.xml verify -Pquality`: the simulator is a separate Maven project; its unit tests, then its broker and Cucumber tests with Mosquitto in Testcontainers, and the same three checks | Same as the quality gate |
| images | Build and scan both images | `docker build` for the platform and the simulator, then Trivy scans the images, operating system packages included (Q6, 3.4) | A Dockerfile does not build, or an image has a HIGH or CRITICAL with a fix |
| images | Push the commit-tagged images | Only on a push to `main`, after the scan: the immutable commit tag goes to the GitHub Container Registry | The push fails |
| result | Check job results | The `needs` results of `backend`, `frontend`, `codeql`, `simulator` and `images`; a skipped or cancelled job fails it | Any of those jobs did not succeed |

**How failures reach the author.** A failed job marks the commit and the pull request with a red check, and `CI result` turns red when any job did not succeed; GitHub notifies the person who triggered the run by e-mail and on the web (every member keeps the GitHub notification setting for failed workflow runs enabled); the run summary shows the failed gate conditions and the coverage. The CI badge at the top of the [README](../README.md) shows the status of `main`.

**Evidence.** On `main` on 2026-12-21 ([run 50868747233](https://github.com/OmniCampus/OmniCampus/actions/runs/50868747233)), CI passed with 948 unit tests, 913 integration tests (including 249 Cucumber scenario runs across 46 feature files), 181 web UI tests across 26 files (Lighthouse desktop login scores: 100 performance, 100 accessibility, 100 best practices, 100 SEO), and the simulator's 48 unit and 12 integration tests (one skipped: the `@manual` scenario), with 0 Checkstyle violations, 0 SpotBugs findings, 0 HIGH/CRITICAL Trivy findings, CodeQL passing, JaCoCo at 98.5 % line and 92.9 % branch coverage, the SonarQube Cloud quality gate passing, Xray executions imported into `SCRUM-903` (`SCRUM-1188` and `SCRUM-1189`) and deployment to the VM succeeding; the separate browser workflow passed its 26 Playwright and axe-core tests on the same day ([run 50786232639](https://github.com/OmniCampus/OmniCampus/actions/runs/50786232639)). At the end of I4, the run of the `iter4` tag on `main` ([run 49404298077](https://github.com/OmniCampus/OmniCampus/actions/runs/49404298077)) passed with 862 unit tests, 919 integration tests (249 Cucumber scenario runs and 26 browser tests among them), 141 web UI tests, and the simulator's 28 unit and 10 integration tests (one skipped: the `@manual` scenario), with 0 Checkstyle violations, 0 SpotBugs findings, the JaCoCo check (98.5 % line and 92.8 % branch coverage) and the quality gate passing; it ended with the deployment to the VM. At the end of I3, `mvn -B verify -Pquality` on the branch of SCRUM-90 ran 342 unit tests and 351 integration and Cucumber tests (87 scenario runs), with Checkstyle, SpotBugs and the JaCoCo check passing (99.0 % line and 94.7 % branch coverage). The run of the `iter2` tag on `main` ([`iter2`](https://github.com/OmniCampus/OmniCampus/tree/iter2)): 154 unit tests, 172 integration and Cucumber tests (35 scenario runs), the simulator's 28 unit, 6 broker and 3 Cucumber tests, with the JaCoCo check and the quality gate passing. Earlier evidence of a failing gate is in 3.3.

**Changes to the pipeline**

| Iteration | Change |
|---|---|
| I4 | Separate `load.yml` workflow for k6, run on demand on the self-hosted runner (5.4), done in SCRUM-25. The Playwright journeys stay in the main build instead of a separate `e2e.yml`: they take about half a minute and stop a broken flow before the merge, which a nightly run would only report afterwards (SCRUM-26) |
| I5 | The Playwright journeys moved from the main build to their own workflow, `e2e.yml` (5.3), as the guidelines ask (T4). The price is that a broken page can reach `main` and be reported only by the nightly run, so the author runs `mvn verify -Pe2e` before asking for review when a page changes |

#### Continuous delivery

**Containers.** The [Dockerfile](../Dockerfile) builds the platform in three stages: the React SPA with `node:22-alpine`, the Spring Boot jar with the SPA inside it with `maven:3.9-eclipse-temurin-21`, and a runtime image on `eclipse-temurin:21-jre-noble` (Ubuntu 24.04 LTS) that takes the Ubuntu security fixes published after the base image was built (the image scan of Q6 found a HIGH in glibc on 2026-12-09), run as an unprivileged user (as the simulator is); the SPA dependencies are installed without lifecycle scripts, as in CI. The [docker-compose.yml](../docker-compose.yml) describes the services: `db` (PostgreSQL 16 with a named volume and a health check) `app` (started when `db` is healthy), `mqtt` (Eclipse Mosquitto 2 with a health check) and `simulator` (the fleet simulator, built from [simulator/Dockerfile](../simulator/Dockerfile) and started when `mqtt` is healthy). The platform does not depend on the simulator, so stopping it leaves the last known bike state in place; the platform subscribes to `mqtt` from SCRUM-81. The broker accepts anonymous clients, so the production override must not publish its port on the VM.

**Production environment.** The application runs on the VM provided by the teaching staff, with Docker Compose and the production override [docker-compose.prod.yml](../docker-compose.prod.yml): it runs the published images instead of building them, takes the database password, the JWT secret and the Grafana admin password from the environment and refuses to start without them, publishes only port 80 of the nginx reverse proxy (the database, MQTT broker, Prometheus and blackbox exporter have no published ports), and restarts the services with the VM. The `images`, `publish` and `deploy` jobs of the [CI workflow](../.github/workflows/ci.yml), after the test jobs, do the rest:

1. on every pull request and on `main`, the `images` job builds both images and scans them with Trivy, so a broken or vulnerable Dockerfile is caught before the merge;
2. on a push to `main`, `images` pushes the immutable commit-tagged images after the scan; once `CI result` passed, the `publish` job moves the `main` tag to them (4.4). Publishing and deploying run only on pushes to `main`, never on pull requests, so code from a fork never runs with write access; a first version based on `workflow_run` was refused by the SonarCloud gate for exactly that risk (rule githubactions:S7631);
3. the `deploy` job runs on a GitHub Actions self-hosted runner installed on the VM (labels `self-hosted`, `omnicampus-vm`; the VM is reachable only from the university network, so the runner pulls work from GitHub). It runs [scripts/deploy.sh](../scripts/deploy.sh), which pulls the platform and simulator images, pulls the four pinned proxy and observability images only when missing, starts the stack with `docker compose up -d` and force-recreates the services configured from mounted files (proxy, Prometheus, blackbox exporter and Grafana), waits up to 3 minutes for `/actuator/health` to report `UP` through the proxy, and then checks the web page, the login of the demo operator and the list of terminals. If any of that fails, it prints the platform logs, goes back to the last version that passed, and fails the run;
4. Flyway migrates the schema at start-up, and the `demo` profile loads representative data: the simulator's fleet (terminals and bikes) and one account per role, named after the personas of the Product Specification (operator Sofia Martins, technician Bruno Matias, client manager Helena Duarte, an admin, and the end users Inês Carvalho and Tomás Ribeiro, all `@uvs.example`). Their password comes from `DEMO_PASSWORD`, never from the repository; without it no account is created, and a password shorter than 8 characters stops the start.

The deploy job has been on since 2026-12-14 (D4). It runs only while the repository variable `DEPLOY_ENABLED` is `true`, so it can be turned off if the VM or its runner is unavailable. [deployment.md](deployment.md) says how the VM, the runner and the secrets are set up, and how the public repository is protected from runs of forks on that runner: the secrets `DB_PASSWORD`, `APP_JWT_SECRET`, `DEMO_PASSWORD` and `STRIPE_SECRET_KEY` in the `production` environment and the repository variable `STRIPE_PUBLISHABLE_KEY` must all be set for Stripe test mode. The `demo` profile also gives the personas some activity (SCRUM-24), loaded once through the application services so the business rules hold and the data follows the schema: Inês Carvalho has a monthly plan with an e-bike, paid with a Stripe test card in test mode (SCRUM-52), Tomás Ribeiro waits in the waiting list for an adapted bike (the demo fleet holds no adapted bike for plans), and Bruno Matias has a ticket for UVS-0011 on his work list, which takes that bike out of service. The fleet mixes e-bikes, cargo and adapted bikes for short use, and UVS-0016 to UVS-0019 are plan bikes.

**Environments.** One production environment for the MVP. A separate staging environment with a promotion step (D5) is not adopted: the team has one VM. Part of what staging would catch is covered before and after the deployment: the tests run against PostgreSQL and Mosquitto in containers, the images are scanned before they are published, and the deploy job checks the new version and goes back to the last good one if a check fails.

### 4.3 System observability

*In place: the health endpoint (SCRUM-20), the metrics endpoint (SCRUM-85), and observability with dashboards and alert rules deployed on the VM (D6).* The monitoring follows the SLOs of the Product Specification (4.2), so that the same targets are checked in tests and watched in production. The availability probe is installed with the observability stack; SLO7 is measured from the first deployment of that stack, on 2026-12-18, to the presentation, so the earlier part of the evaluation period has no samples.

- **Data.** Spring Boot Actuator exposes two endpoints: `/actuator/health`, without details ([ActuatorHealthIT](../src/test/java/pt/ua/tqs/omnicampus/integration/ActuatorHealthIT.java)), which the deploy job waits for and the availability probe calls; and `/actuator/prometheus` (SCRUM-85, [TechnologyMetricsIT](../src/test/java/pt/ua/tqs/omnicampus/integration/TechnologyMetricsIT.java)), with `http_server_requests_seconds` (percentile histograms, for latency and errors), the `omnicampus.telemetry.lag` timer (SLO5) and the `omnicampus.telemetry.stale.bikes` gauge. The proxy lets `/actuator/health` through and returns 403 for `/actuator/prometheus` from outside, which Prometheus scrapes on the Docker network. These are aggregate measures, with routes as patterns and no personal data; anonymous Grafana viewers can still query them through `/grafana/`, so the 403 hides only the raw endpoint, not the metrics. The client backoffice shows the same figures for the last hour and day at `GET /api/kpis/technology`, checked against the SLOs.
- **Collection and dashboards.** The production override runs Prometheus, the blackbox exporter and Grafana in containers on the VM. Prometheus scrapes `/actuator/prometheus` every 15 seconds and keeps 45 days of data in a named volume; the blackbox exporter HTTP-probes `/actuator/health` every 30 seconds (SLO7), and the proxy serves Grafana at `/grafana/`. Grafana shows the provisioned *OmniCampus SLOs* dashboard (latency p95 of SLO1 and SLO2, 5xx share of SLO3, telemetry lag p95 of SLO5, SLO7 availability and current probe, stale bikes and readings per second); anonymous viewers see it read-only, and the admin account uses `GRAFANA_ADMIN_PASSWORD`. The dashboard link is in the README bookmarks.
- **Alerts.** Grafana provisions the alert rules below, evaluated every minute and shown in its alert list; no external notification contact point is configured (the team follows them in Grafana):

| SLO | Alert fires when (5-minute window, unless stated) |
|---|---|
| SLO1 | p95 of `POST /api/reservations` > 500 ms |
| SLO2 | p95 of `GET /api/terminals` > 300 ms |
| SLO3 | share of 5xx responses > 1 % |
| SLO5 | p95 telemetry lag > 5 s |
| SLO7 | health probe failing for 2 minutes, or availability below 99 % in the measurement window |

SLO4 (no double reservation) and SLO6 (fines within 1 minute) are guaranteed by design and checked by tests (5.2, 5.4), not by alerts.

### 4.4 Artifacts repository (optional)

The container images `ghcr.io/omnicampus/omnicampus-app` and `ghcr.io/omnicampus/omnicampus-simulator` are published to the GitHub Container Registry by the `images` job of the CI workflow, tagged with the commit (12 characters of its SHA) and with `main`, so that any merged commit can be redeployed. *Future improvement:* also tag them with the iteration tag (`iter4`, …, `final_v1`). The jar is not published separately: it lives inside the image, and the JaCoCo report of each run is kept as a workflow artifact.

---

## 5 Continuous testing

### 5.1 Overall testing strategy and test development practice

The strategy is risk-based: each kind of risk is covered at the lowest level that can catch it, and every test runs in the pipeline at a defined moment.

| Risk | Test level | Tools | Where | When it runs |
|---|---|---|---|---|
| A business rule is wrong (BR-01 to BR-34) | Unit | JUnit 5, AssertJ, Mockito | `src/test/java`, `*Test` | Every CI run (Surefire) |
| Persistence, API contract, security, concurrency, adapters fail | Integration | Spring Boot Test, MockMvc, Testcontainers (PostgreSQL, Mosquitto) | `src/test/java`, `*IT` | Every CI run (Failsafe) |
| A story does not do what the user expects | Acceptance (BDD) | Cucumber 8 with Spring, over the REST API | `.feature` files and `bdd` steps, run by `CucumberIT` | Every CI run (Failsafe) |
| A core flow is broken in the browser | End-to-end | Playwright for Java | `e2e/*IT` | Every night, at each tag and on demand (`e2e.yml`) |
| The system is too slow or fails under load | Performance | k6 | `k6/` (I4) | On demand, and before each checkpoint from I4 |
| Unknown problems | Exploratory | Session charters | `docs/qa/exploratory/` | Once per iteration from I3 |

**Policies**

- **Tests gate the pipeline.** A failing unit, integration or Cucumber test fails `mvn verify` and the CI job, so the pull request cannot be merged (3.3, 4.1). Tests are never skipped or disabled to make a build pass; a test that must be disabled has a Jira bug and the reason in `@Disabled("SCRUM-nn …")`.
- **Flaky tests** are treated as bugs: the first person who sees one opens a Jira bug, and it is fixed or disabled with that bug key within one working day. Re-running CI until it passes is not a fix.
- **Time-based rules** (no-shows, offer expiry, late-return fines, SLA flags) are tested with a fixed or controllable `Clock`, never by waiting.
- **Regression.** A bug is fixed with a test that fails first and reproduces it.
- **BDD.** The Gherkin scenarios written in grooming are the acceptance tests of the story (5.3).
- **TDD (T6).** From I3 the stories are developed test-first. The evidence is a commit with the failing tests (`SCRUM-<key> test: …`) before the commit with the implementation, and [AGENTS.md](../AGENTS.md) gives coding agents the same rule.

### 5.2 Developer-facing tests (unit, integration, API)

**Kept apart in the build.** Unit tests (`*Test`) are run by Surefire in the `test` phase: `mvn test` runs them in seconds, with no Docker. Integration and Cucumber tests (`*IT`) are run by Failsafe in the `integration-test` and `verify` phases: `mvn verify` runs everything and needs Docker. JaCoCo measures both.

**Unit tests (open box).** A developer writes unit tests for every domain class and application service that holds a business rule, in the same pull request as the rule. They check the rule's values and boundaries, its error cases, and the state machines of the Product Specification (section 3). The most relevant ones are:

- the availability check (BR-04): state, battery threshold with 19/20/21 %, telemetry age with 4:59 and 5:00 minutes, plan hold, bike type per user group;
- the bike lifecycle (BR-26): every transition of the state diagram, and every invalid transition rejected (state-transition testing, 5.5);
- reservation rules (BR-06, BR-07): maximum duration with 120 and 121 minutes, start in the past, one active reservation per user;
- fine calculators (BR-19 to BR-21): per started 15 minutes, the 10.00 EUR cap, the deposit limit, the third no-show within 30 days;
- waiting-list ordering and offers (BR-16 to BR-18), and SLA deadlines and flags (BR-29, BR-30).

Services are tested with their ports and other modules mocked; domain classes need no mocks.

**Integration tests.** All `*IT` classes that need the application extend [AbstractOmniCampusIT](../src/test/java/pt/ua/tqs/omnicampus/integration/AbstractOmniCampusIT.java), which starts the Spring context with the `test` profile against one PostgreSQL 16 container shared by the whole run. The Flyway migrations run on that container and Hibernate validates the schema against them, so a migration that does not match the entities fails the build.

| Area | Policy |
|---|---|
| Persistence | Every repository query written by hand, and every database constraint a rule depends on (uniqueness of terminal names and frame numbers, BR-27), is tested against PostgreSQL, never against an in-memory database |
| REST API | Each endpoint is tested with MockMvc through the security filter chain: success, validation errors (400 with Problem Details), business rule violations (4xx with Problem Details and the message of the acceptance criteria), and authorization (401 anonymous, 403 forbidden role, allowed roles) |
| Concurrency | BR-08 and SLO4: a test starts concurrent reservations of the same bike and checks that exactly one is confirmed |
| Telemetry adapter | An `*IT` publishes messages to Eclipse Mosquitto in a Testcontainers container and checks, with Awaitility, that the bike state is updated, and that unknown bikes, malformed payloads and out-of-order readings are discarded and counted (BR-32). The business scenarios run with an in-memory implementation of the telemetry port, which proves the adapter can be replaced (SCRUM-81) |
| Simulator contract | The telemetry and fault payloads are described by a JSON schema in the repository. The simulator's tests validate the messages it produces against it, and the adapter's tests use examples that conform to it; a change to the payload changes the schema in the same pull request |
| Payment adapter | The gateway is simulated in the other integration and BDD tests and the card token decides its answer: authorised, declined, no answer or unavailable. The tests check that a failure before the charge is retried with the same key, that a charge without an answer is never sent again but reconciled under its key, and that a key or a fine is never charged twice (BR-25). The Stripe adapter (`StripePaymentGateway`) is tested against a WireMock stub of the Stripe endpoints (Customers, PaymentMethods, PaymentIntents, Refunds) that authorises, declines (402), times out or rejects an idempotency key on demand: the EUR cents amount, the `Idempotency-Key` header on create/refund calls, attaching Stripe's test PaymentMethod, retrieving an attempt's PaymentIntent by its stored reference and the payment-card/customer references (BR-25) |
| Time-based jobs | Each scheduled job is tested by advancing a controllable clock and calling the job, e.g. fines created within 1 minute of the end of a ride (SLO6) |

### 5.3 Acceptance testing

**Which stories, who and when.** Every *Must* story has Gherkin scenarios before it enters a sprint (definition of ready, 2.2); *Should* and *Could* stories get them in the grooming before their sprint. The Product Owner writes them with the team during grooming, from the story's business rules, and they are recorded in Jira and in the [backlog document](requirements/epics-and-user-stories.md).

**How they are automated (closed box).** The story owner copies the scenarios to a `.feature` file under `src/test/resources/pt/ua/tqs/omnicampus/bdd/<module>/`, tagged with the story key, and implements the steps in `pt.ua.tqs.omnicampus.bdd.steps`. The steps act only through the REST API of the application started on a random port with the PostgreSQL container ([CucumberSpringConfig](../src/test/java/pt/ua/tqs/omnicampus/bdd/CucumberSpringConfig.java)), never by calling internal classes; external systems are replaced as in 5.2 (in-memory telemetry port and test payment gateway; WireMock for the Stripe adapter tests), and time by a controllable clock.

The steps write directly to the database only where the API offers no way, always to prepare a scenario:

- the first admin ([FleetFixture](../src/test/java/pt/ua/tqs/omnicampus/bdd/steps/FleetFixture.java)): registration creates end users and only an admin gives a role. Every other account registers through the API, and that admin gives it its role (SCRUM-69). `FleetFixture` also signs the tokens of these users instead of logging them in; logging in has its own scenarios;
- the account that the registration scenarios of SCRUM-64 need to be free ([RegistrationSteps](../src/test/java/pt/ua/tqs/omnicampus/bdd/steps/RegistrationSteps.java)): the API never deletes an account;
- the plan bikes, requests and offers that other tests leave in the shared database (`emptyWaitingList` and `noFreePlanBike`, also in `FleetFixture`): only the applicant can withdraw a request, and no endpoint lists those of everyone. The scenarios of SCRUM-56 and SCRUM-86 withdraw their own requests through the API when they end;
- the rule changes of SCRUM-84 ([PolicySteps](../src/test/java/pt/ua/tqs/omnicampus/bdd/steps/PolicySteps.java)), which the API keeps as a record and never deletes;
- the bike states of SCRUM-41 ([AvailabilitySteps](../src/test/java/pt/ua/tqs/omnicampus/bdd/steps/AvailabilitySteps.java)), because one step needs every state at once, and the fine that becomes unpaid during a ride of SCRUM-62 ([UnpaidFinesSteps](../src/test/java/pt/ua/tqs/omnicampus/bdd/steps/UnpaidFinesSteps.java)), because no endpoint creates a fine.

A scenario that changes in grooming is changed in the `.feature` file in the same iteration. The initial [smoke.feature](../src/test/resources/pt/ua/tqs/omnicampus/bdd/smoke.feature) (`SCRUM-92`) only proves that the Cucumber harness runs in CI; its steps call domain classes directly, while all story scenarios run through the REST API.

**Web UI automation.** The end-to-end tests use **Playwright for Java** with JUnit 5, without Cucumber: the acceptance scenarios are already automated at the API level, and the browser tests only check that the core flows work through the UI (4.1, definition of done). They select elements by role and accessible name (so a control without an accessible name is noticed), check one flow with the keyboard only (3.4), and run against the platform started by the test on a random port, with PostgreSQL in Testcontainers and the fleet created through the API, as the integration tests do (T4). They do not run on every build: `mvn verify` leaves them out and the `e2e` Maven profile (`mvn verify -Pe2e`, after building the SPA) runs only them. The workflow [`e2e.yml`](../.github/workflows/e2e.yml) does so every night on `main`, at each tag, on demand for any branch (`gh workflow run e2e.yml --ref <branch>`), and on a pull request that changes the journeys themselves.

**Link to Xray.** The feature tag (`@SCRUM-45`) and the Xray Test keys on the scenarios link each scenario to its story; the Cucumber JSON report of each run on `main` is imported into Xray (2.3).

### 5.4 Non-functional testing

**Performance (T5).** The SLOs and the test conditions are defined in the [Product Specification, 4.2](productSPECS.md#42-non-functional-requirements-and-slos). The k6 scripts live in `k6/` and use the SLO targets as thresholds, so a run that misses a target fails.

| SLO | Check | Scenario |
|---|---|---|
| SLO1, SLO3, SLO4 | `reserve.js` | 50 virtual users reserve the same bike for the same period at the same instant, then 50 virtual users reserve random bikes and cancel each reservation at once (so the fleet stays free and BR-07 lets them reserve again); thresholds `http_req_duration{name:reserve}` p95 < 500 ms, `http_req_failed` < 1 %, custom counters `double_reservations` == 0 and `one_bike_winners` == 1 (if nobody got the contested bike, the race tested nothing) |
| SLO2, SLO3 | `map.js` | 100 virtual users load the terminals with availability; thresholds p95 < 300 ms and `http_req_failed` < 1 % |
| SLO5 | Simulator load run | 100 simulated bikes at one reading every 5 s; telemetry lag read from `omnicampus.telemetry.lag` |
| SLO6 | Integration test | Controlled clock (5.2) |
| SLO7 | Prometheus probe | Alert in Grafana (4.3) |

Each k6 run ramps up for 1 minute and holds the load for 3 minutes, against the deployed application with the seed data. The runs are started from the `load.yml` workflow on the self-hosted runner, because the VM is reachable only from the university network, on demand and before each checkpoint from I4. Each run exports its summary (`--summary-export`) as a workflow artifact; the results of each iteration are linked here.

- **Only server errors fail a request.** `http_req_failed` counts 5xx and network errors (`k6/lib.js`): a 409 for a bike that is already taken is an answer of the business rules, not a failure of the service (SLO3).
- **Accounts.** The scripts sign in synthetic end users `k6-<scenario>-<n>@uvs.example`, registered on the first run and reused after it, with the password in `K6_PASSWORD` (the workflow passes the `DEMO_PASSWORD` secret). They need available bikes, so the simulator must be sending telemetry.
- **Running them locally.** `K6_PASSWORD=<at least 8 characters> k6 run -e BASE_URL=http://localhost:8080 k6/reserve.js` (and `k6/map.js`); `-e RAMP=20s -e HOLD=40s` shortens a trial run.

*Results on the VM:* every threshold passed at the end of I4 on 2026-12-14 ([run 49354631670](https://github.com/OmniCampus/OmniCampus/actions/runs/49354631670)) and again in I5 on 2026-12-19 ([run 50495436851](https://github.com/OmniCampus/OmniCampus/actions/runs/50495436851)).

| Check | Target | Result (2026-12-14, I4) | Result (2026-12-19, I5) |
|---|---|---|---|
| SLO1: p95 of `POST /api/reservations` | < 500 ms | 32 ms | 21.86 ms |
| SLO2: p95 of `GET /api/terminals` | < 300 ms | 10 ms | 11.66 ms |
| SLO3: failed requests | < 1 % | 0 of 20,144 (`reserve.js`) and 0 of 21,094 (`map.js`) | 0 of 18,092 (`reserve.js`) and 0 of 20,972 (`map.js`) |
| SLO4: double reservations | 0 | 0, with one winner of the contested bike | 0, with one winner of the contested bike |

SLO5 has no load run yet. SLO7 is measured from the first deployment of the observability stack (D6), on 2026-12-18 (4.3). Before the runs on the VM, a local trial run (20 s ramp-up, 40 s hold, on a laptop) passed every threshold, with p95 of 9 ms for `reserve` and 4 ms for `terminals`, 0 % failed requests and one winner of the contested bike.

**Other non-functional tests.** Stress and soak tests (T10) are not adopted. The first one to add in a longer project is a soak run of telemetry ingestion for one hour, to detect a growing lag or memory use. Accessibility is covered in 3.4 (T8).

### 5.5 Other test techniques

- **Boundary value analysis** is required by the definition of done for every rule with a numeric limit (battery threshold, maximum duration, 15-minute blocks, fine caps, offer validity, SLA deadlines).
- **State-transition testing** is used for the three lifecycles of the Product Specification (bike, waiting-list request, maintenance ticket): every valid transition, and every invalid one rejected.
- **Pairwise testing (T7).** Bike availability (BR-04) has interacting inputs: bike state (5 values), battery (below, at and above the threshold, or never reported), telemetry age (fresh, at the edge, stale), usage (short or plan) and charging (yes, no). All combinations are 240; an all-pairs set of 21 cases covers every pair of values, run as one parameterized test ([BikeOfferPairwiseTest](../src/test/java/pt/ua/tqs/omnicampus/unit/BikeOfferPairwiseTest.java)) whose expected offers come from the rule as specified. The single-input boundaries stay in `BikeOfferTest`. The bike type allowed for the user's group joins the model with the rules of use (SCRUM-84).
- **GBFS contract test (T9)** is not adopted, because the MVP has no GBFS feed.

### 5.6 Exploratory testing

*From I3.* Once per iteration, two members run a time-boxed session of 60 minutes on the stories done in the iteration, following a charter in the form *explore (target) with (resources) to discover (information)*. For example: "explore short reservations with two browsers and the simulator to discover how concurrent use and battery changes affect availability". The tester keeps notes of what was tried, the problems found and the questions raised, in `docs/qa/exploratory/<iteration>-<charter>.md`. Each problem becomes a Jira bug with the steps to reproduce, fixed with a regression test that fails first (5.1); each new idea becomes a backlog item for the Product Owner.

*What was done.* The repository has the notes of one session, of I5: [all roles on the deployed application](qa/exploratory/i5-all-roles.md), run with AI agents on 2026-12-17. It found 9 problems, fixed with regression tests under SCRUM-28 in [PR #121](https://github.com/OmniCampus/OmniCampus/pull/121) instead of one Jira bug each.

---

## 6 AI and agents in quality engineering

### 6.1 Team policy for the use of AI

AI assistants and agents may be used for production code, tests, documentation and reviews, within the course rules (guidelines, 6.2) and the rules below. AI is a tool of the author, never an author: the team is accountable for every merged change.

**Do**

- Give the agent the context it needs: the story, its Gherkin scenarios and business rules, `AGENTS.md`, and the relevant code.
- Read and understand every line before you commit it. At a checkpoint, any member may be asked to explain any merged code.
- Check that every test written with AI fails when the rule it tests is broken: change the rule in the code, run the test, and see it fail. A test that still passes is useless.
- Check APIs and annotations against the official documentation, especially for Spring Boot 4, Cucumber 8 and JUnit 6, which are newer than what many models were trained on.
- Label every pull request (`ai:none`, `ai:assisted`, `ai:generated`) and record the AI review findings (3.2).
- Prefer small, reviewable changes: one story, one branch, one pull request, also for agents.

**Don't**

- Don't give AI services secrets, tokens, credentials or personal data, including `SONAR_TOKEN`, the Xray credentials and the `.env` files; use synthetic test data only.
- Don't let an agent approve, merge, push to `main`, or change repository settings, secrets or the protection rules.
- Don't accept a change to a test's expected values just to make the build pass, and don't accept new suppressions or exclusions (Checkstyle, SpotBugs, SonarQube Cloud) proposed by an AI without a reason that the reviewer agrees with.
- Don't add a dependency suggested by an AI without checking that it exists, is maintained and has a compatible licence (3.4).
- Don't paste AI output into the reports without checking every fact against the repository, Jira or the run it describes.

The QA Engineer checks these rules at each iteration on a sample of the merged pull requests and reports deviations in the retrospective.

### 6.2 Declaration of AI use

One declaration for the whole project, updated at every iteration. Each member adds the tools they used.

| Member | Tool or agent (and model) | Used for | How the output was verified |
|---|---|---|---|
| Gabriel Riquito | Claude Code (Claude Opus 5.5) | Drafting and completing this QA Manual (iteration I2), and checking its statements against the repository, the CI runs on GitHub and the assignment guidelines | Every statement and evidence link was checked by the QA Manual's owner against the repository files, the GitHub Actions runs and the pull requests; the manual is reviewed by another member in its pull request |
| Gabriel Riquito | Claude Code (Claude Opus 5.5) | The pull requests of I2 to I4: [#31](https://github.com/OmniCampus/OmniCampus/pull/31), [#32](https://github.com/OmniCampus/OmniCampus/pull/32) and [#33](https://github.com/OmniCampus/OmniCampus/pull/33) (`ai:generated`: dependency scanning, continuous delivery, demo accounts), and [#35](https://github.com/OmniCampus/OmniCampus/pull/35) and [#69](https://github.com/OmniCampus/OmniCampus/pull/69) to [#73](https://github.com/OmniCampus/OmniCampus/pull/73) (`ai:assisted`: REST API, demo data, k6 load test, end-to-end tests, valued practices, SCRUM-53). Also the closed [#10](https://github.com/OmniCampus/OmniCampus/pull/10), [#11](https://github.com/OmniCampus/OmniCampus/pull/11) and [#34](https://github.com/OmniCampus/OmniCampus/pull/34) (`ai:generated`: SCRUM-71, SCRUM-41 and SCRUM-55), whose work reached `main` through other pull requests | CI on every pull request (`mvn verify -Pquality`), and the review and approval of another member |
| Gabriel Riquito | Claude Code (Claude Opus 5.5) | The pull requests of I5: [#114](https://github.com/OmniCampus/OmniCampus/pull/114), [#122](https://github.com/OmniCampus/OmniCampus/pull/122) to [#125](https://github.com/OmniCampus/OmniCampus/pull/125) and [#134](https://github.com/OmniCampus/OmniCampus/pull/134) (`ai:generated`: reports, runtime images, Cucumber steps through the API, the AI data and the analysis of 6.6); filling in the findings tables of #54, #55, #56 and #58 after their merge; reading the sprint in Jira | CI on every pull request, and `mvn verify -Pquality` before pushing the Cucumber steps; the AI data was counted by script from GitHub, and the reviewer recounted the labels, the pull request sizes and the totals of the CSV, not the review rounds or the CI runs; the filled-in tables mark the rows their author has to confirm; every pull request approved by another member |
| Gabriel Riquito | Claude Code (Claude Opus 5.5) | Drafting the reviews posted from my account on #5 to #8, #16 to #25, #51, #74, #94, #96 to #103, #105 to #108, #118 and #119: the agent read the diff, the tests and the CI run, and wrote the findings and the verdict. None of them said so when it was posted (AI3) | Each review was read before it was posted; the decisions of the authors are in [ai-review-findings.csv](qa/ai/ai-review-findings.csv) for the pull requests in the data, where three findings have none (#97, #98 and #100) |
| Afonso Santos | OpenCode (DeepSeek V4.1 Flash) | The `ai:generated` pull requests [#5](https://github.com/OmniCampus/OmniCampus/pull/5) to [#9](https://github.com/OmniCampus/OmniCampus/pull/9), [#29](https://github.com/OmniCampus/OmniCampus/pull/29), [#30](https://github.com/OmniCampus/OmniCampus/pull/30), [#51](https://github.com/OmniCampus/OmniCampus/pull/51), [#53](https://github.com/OmniCampus/OmniCampus/pull/53), [#61](https://github.com/OmniCampus/OmniCampus/pull/61) to [#68](https://github.com/OmniCampus/OmniCampus/pull/68), [#75](https://github.com/OmniCampus/OmniCampus/pull/75) to [#78](https://github.com/OmniCampus/OmniCampus/pull/78), [#88](https://github.com/OmniCampus/OmniCampus/pull/88), [#90](https://github.com/OmniCampus/OmniCampus/pull/90), [#91](https://github.com/OmniCampus/OmniCampus/pull/91), [#116](https://github.com/OmniCampus/OmniCampus/pull/116) to [#121](https://github.com/OmniCampus/OmniCampus/pull/121), [#133](https://github.com/OmniCampus/OmniCampus/pull/133) and [#136](https://github.com/OmniCampus/OmniCampus/pull/136): registration, login, role-based access and terminals, the Salt Line web UI, plans, fines, waiting list and rules, fault tickets, Xray and CI, Stripe test-mode payments, deployment and observability, UI fixes, and the final reports and this declaration (SCRUM-29 and SCRUM-1124) | CI on every pull request (`mvn verify -Pquality`, frontend lint, build and tests) and the review and approval of another member; the exploratory findings were repeated on the deployed application and fixed with regression tests; the reports were checked against the repository, Jira and the CI runs |
| Afonso Santos | OpenCode subagents (DeepSeek V4.1 Flash) | The exploratory session of I5 on the deployed application with every role, the problems found and their notes ([i5-all-roles.md](qa/exploratory/i5-all-roles.md)), and the fixes and regression tests of [#121](https://github.com/OmniCampus/OmniCampus/pull/121) | Each finding was repeated on the deployed application, fixed with a regression test, and the pull request was reviewed and approved by another member |
| João Silva | Antigravity (Gemini Neon, Medium to Extra High, mostly High) | The pull requests of I4–I5: [#94](https://github.com/OmniCampus/OmniCampus/pull/94) and [#95](https://github.com/OmniCampus/OmniCampus/pull/95) (`ai:assisted`: tagging the 117 remaining Cucumber scenarios with Xray Test keys across 25 `.feature` files, fixing the Dependabot `SONAR_TOKEN` guard in CI, a SpotBugs warning in `ApiExceptionHandler` and unpaid-fines Xray scenario names); assisting with pull request reviews ([#109](https://github.com/OmniCampus/OmniCampus/pull/109), [#113](https://github.com/OmniCampus/OmniCampus/pull/113)) and Dependabot triage ([#42](https://github.com/OmniCampus/OmniCampus/pull/42), [#45](https://github.com/OmniCampus/OmniCampus/pull/45), [#93](https://github.com/OmniCampus/OmniCampus/pull/93), [#104](https://github.com/OmniCampus/OmniCampus/pull/104)); collecting Xray/PM5 evidence (Test Plan `SCRUM-903`, `SCRUM-29`) and updating the final reports and PDFs in Sprint 6 | Manually checked the Xray Requirement Traceability Report to confirm the Epic → Story → Test → passing Test Execution chain (did not check every key/link 1-to-1); quick local check `mvn -B test checkstyle:check spotbugs:check -Pquality` run by the agent on #95; quick manual skim of the diffs (no defects were caught through that skim); green CI (`mvn -B verify -Pquality`) on every pull request and review and approval by another team member |
| David Cálix | Claude Code (Claude Opus 5.5) | The pull requests labelled `ai:generated` from [#12](https://github.com/OmniCampus/OmniCampus/pull/12) to [#132](https://github.com/OmniCampus/OmniCampus/pull/132): stories of reservations, rides, fines, payments, plans and the backoffice, written test-first from the Jira story and its business rules; the answers to review findings; the Xray and report updates; the critical analysis of 6.6, the closing of the reports and the final presentation | `mvn -B verify -Pquality` before each push, breaking each new rule once to see its test go red, the CI run of the pull request and the approval of another member; the decisions on the review findings are mine and are in the findings tables |

### 6.3 Agent instructions and coordination

The agent instructions are versioned in [AGENTS.md](../AGENTS.md), at the root of the repository, read by most coding agents. Tool-specific files (for example `CLAUDE.md` or `.github/copilot-instructions.md`) only point to `AGENTS.md`, so there is one source. It covers:

- the project in two sentences and the module structure (3.1);
- the build and test commands, and the rule to run `mvn verify -Pquality` before opening a pull request;
- the code style and the test rules of 3.1, and the naming of tests;
- the definition of done (4.1) and the branch, commit and pull request conventions, including the AI label;
- what an agent must never do (6.1).

**Maintenance.** The QA Engineer maintains `AGENTS.md`. Any pull request that changes sections 3.1, 3.4, 4.1, 5 or 6.1 of this manual updates `AGENTS.md` in the same pull request, and the reviewer checks the two agree (review checklist, 3.2).

**Coordination of several agents (AI6)** is not adopted as a practice of the team. As a rule each member worked with one agent on their own branch, and what the agents produced came together through pull requests, CI and human review, not through other agents. With four members and stories of one branch each, a process to divide work among agents would have added more changes to review, when most generated pull requests were already over the guide of 400 lines (6.6). There was one exception: in [#121](https://github.com/OmniCampus/OmniCampus/pull/121) one member used subagents for the exploratory session of I5 ([notes](qa/exploratory/i5-all-roles.md)) and for the fixes that followed. It was a single use, and how the work was divided among them was not recorded, so the team does not present it as an adopted practice.

### 6.4 Specification-driven generation

At least two stories are generated from their specification (AI4): in I2, SCRUM-81 (task SCRUM-14) and SCRUM-45. Candidates are *Must* stories with complete Gherkin scenarios and self-contained rules, such as SCRUM-70 (Register a terminal) or SCRUM-71 (Register a bike).

**Procedure**

1. The story owner prepares the input: the Gherkin scenarios and business rules of the story, as in Jira, and `AGENTS.md`. The change is described as an [OpenSpec](https://openspec.dev) change in `openspec/changes/<change>/`: `proposal.md` (why, scope, business rules), one delta spec per capability with the story's scenarios, `design.md` (decisions and deviations from the architecture) and `tasks.md`. `openspec validate <change> --strict` must pass. The project context and the rules for each artifact are in [`openspec/config.yaml`](../openspec/config.yaml). After the pull request is approved, `openspec archive <change>` moves the specs to `openspec/specs/`.
2. The agent works on the story's branch (`SCRUM-70-register-terminal`): it writes the `.feature` file first, then the steps, the unit and integration tests and the implementation, runs `mvn verify -Pquality`, and opens a pull request labelled `ai:generated`, with the prompt and the specification linked in the description.
3. CI and the human review decide, as for any other pull request (3.2). The scenarios given to the agent must not be changed to fit the implementation; a scenario found to be wrong goes back to the Product Owner.
4. The story owner records below what had to be corrected and why.

| Story | Specification | Pull request | Corrections in review, and why |
|---|---|---|---|
| SCRUM-81 Ingest telemetry through a single adapter (I2, SCRUM-14) | Jira scenarios and BR-32, as the OpenSpec change [`scrum-81-ingest-telemetry`](../openspec/changes/archive/2026-11-30-scrum-81-ingest-telemetry/) (proposal, specs, design, tasks) | Branch `SCRUM-81-ingest-telemetry-through-a-single-adapter` | Integration with SCRUM-41: the freshness check of BR-04 moved into the new aggregate availability query, and its consistency test gained a bike with old telemetry; SpotBugs flagged two fields written only by the bulk update, fixed by starting a new bike at its terminal |
| SCRUM-45 Reserve a bike for a period (I2) | Jira scenarios and BR-04, BR-06, BR-07, BR-08, as the OpenSpec change [`scrum-45-reserve-a-bike`](../openspec/changes/archive/2026-11-30-scrum-45-reserve-a-bike/); one open question for the Product Owner in its design | Branch `SCRUM-45-reserve-a-bike-for-a-period` | Integration with SCRUM-66: listing reservations goes through its ownership rule (`AppUser.canReadReservationsOf`), so an unknown caller is refused; two step definitions were fixed (time parameter type, scenario-scoped session used from another thread), the scenarios were not changed |

### 6.5 Agents in the CI pipeline

Not adopted (AI7). No workflow calls an AI service, so no AI credential is kept in the repository and no check depends on an answer that can change between runs. AI reviews are started by a member outside the pipeline (3.2). An agent in the pipeline could summarise pull requests or triage failed runs as comments; it would need a read-only token and could never approve or merge.

### 6.6 Critical analysis of AI's contribution

Written at the end of I5 from the data collected on 2026-12-17: the numbers, how they were counted and their limits are in [ai-contribution-data.md](qa/ai/ai-contribution-data.md), and each review finding is in [ai-review-findings.csv](qa/ai/ai-review-findings.csv). The pull requests differ in size and kind, so the numbers show what happened, not what the AI alone caused.

**How much of the merged work was produced by AI?** Almost all of it. Of the 86 merged pull requests (without Dependabot), 73 (85 %) are `ai:generated` and 8 (9 %) `ai:assisted`; none is `ai:none`, and the 5 without a label were merged in the first two weeks, up to 2026-12-01. Agents wrote most of the code, the tests and the documents, and every pull request was merged by a member, never by an agent (6.1). How each member used AI for the stories, the scenarios and the reports is in their declaration (6.2). The label is the author's own judgement, so the line between *generated* and *assisted* is not exact.

**Were the AI reviews useful?** Yes, when someone answered them. Of the 176 findings of declared AI reviews, 109 were accepted, 18 rejected and 12 deferred: 78 % of the 139 with a decision. The most useful were about tests (28 of 31 accepted), structure and standards (21 of 26), correctness (32 of the 33 with a decision), such as the wrong priority tier of staff with a verified distance ([#30](https://github.com/OmniCampus/OmniCampus/pull/30), BR-16), and security (all 5 with a decision), such as a card number accepted as a token ([#60](https://github.com/OmniCampus/OmniCampus/pull/60)). The least useful were about process and documentation (8 of 26 accepted, 7 rejected), mostly the size of a pull request whose story could not be split further, or a Jira key that a `chore-` branch must not carry (4.1). Findings on scope were often deferred to a later story (9 of 37), which is the right place for them. The weak part was recording, not the reviews: when the data was collected only 10 of the 81 `ai:*` pull requests had their findings table filled in, 37 findings have no decision on record, [#12](https://github.com/OmniCampus/OmniCampus/pull/12) was merged with its 14 findings unanswered (3 marked important; [#127](https://github.com/OmniCampus/OmniCampus/pull/127) answered them on 2026-12-18), and the reviews posted from one member's account on 31 pull requests were drafted with AI but not declared as such: #74, #94, #96 to #103 and #105 to #108, found when the data was collected, and #5 to #8, #16 to #25, #51, #118 and #119, declared later by that member (6.2), whose findings the data does not count.

**Did AI output need rework?** Often. 37 of the 73 `ai:generated` pull requests (51 %) had changes requested, and 44 got commits after the first review (162 commits in all); none of the 8 `ai:assisted` ones had changes requested. The generated pull requests were large: a median of 648 changed lines, and 49 of 73 over the guide of 400 lines (3.2), which makes a review slower and less thorough. Bugs were not traced to their origin (no Jira item has the `ai-defect` label), so the rework after the merge cannot be counted. AI also found bugs: in the exploratory session of I5 ([exploratory notes](qa/exploratory/i5-all-roles.md)), AI agents started by a member explored the deployed application with every role and found 9 rule and state bugs that the tests, also mostly generated, had missed, such as a deposit kept after a late return (BR-20) and a ride started on an ended plan answering 500 (BR-13); all were fixed in [#121](https://github.com/OmniCampus/OmniCampus/pull/121) with a regression test. Most of the code involved was generated, but the cause of each bug was not recorded.

**Did AI output pass the gates?** Not always at the first try, and the gates stopped it. 55 of the 285 CI runs of `ai:generated` pull requests failed (19 %), against 1 of 16 for `ai:assisted`. Of the 36 jobs that failed on tests, 26 include `PlanPaymentIT`, which counted rows of the shared test database, so it failed because of what other tests had left there, until [#82](https://github.com/OmniCampus/OmniCampus/pull/82) fixed it; the other failed jobs were the SonarCloud quality gate (8), SpotBugs (6, on the stacked #5 to #8), compilation (5) and single cases. Since 2026-12-13, when `main` became protected (4.1), a red `CI result` blocks the merge.

**What did specification-driven generation give?** For SCRUM-81 and SCRUM-45 (6.4), the scenarios given to the agent were not changed. The corrections were where the story met other work done at the same time, the availability query of SCRUM-41 and the ownership rule of SCRUM-66, plus two fields flagged by SpotBugs and two step definitions. A specification describes one story, not how it fits with the stories built beside it.

**What the team would do differently**

1. **Record the findings before the approval, not after the merge.** The reviewer approves only when the *AI review findings* table is filled in, and a CI check fails a pull request labelled `ai:*` whose table is empty. Reviews drafted with AI say so in their first line.
2. **Keep agent pull requests small.** Give the agent one slice of a story at a time, so that most pull requests stay under 400 lines and each review is read in full.
3. **Trace bugs from the start.** Open a Jira Bug for every defect found after a merge, with `ai-defect` when it came from AI output, and run an exploratory session in every iteration, not only before the presentation.
4. **Isolate the tests from the first day.** A test that depends on the rows left by others, like `PlanPaymentIT`, turned 12 pull requests red for a reason that had nothing to do with their change.
5. **Give the agent the neighbouring work.** In specification-driven generation, add to the input the stories being built in the same iteration that touch the same data.

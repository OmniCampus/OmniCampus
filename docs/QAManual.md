# OmniCampus: quality manual

**Team:** David Cálix [125043], João Silva [120610], Gabriel Riquito [126427], Afonso Santos [125834]

**Version:** draft, iteration I2, 2026-11-17

---

## 1 Practices compliance analysis

Status of each practice of the assignment guidelines (section 5). E = expected, V = valued. *Planned* means the practice is decided and described in this manual but not yet in place; this table is updated at the end of every iteration.

| ID | Practice | Level | Status | Evidence/Notes |
|---|---|---|---|---|
| PM1 | Scrum-like management in Jira | E | Done | Jira project SCRUM with product backlog, weekly sprints and board; see 2.2. *Link to the board.* |
| PM2 | User stories with points and acceptance criteria | E | Done | 46 stories, each with story points, Gherkin or checklist acceptance criteria and its business rules ([backlog](requirements/epics-and-user-stories.md)) |
| PM3 | Jira linked to Git | E | Partial | Story key in branch names, commits and PR titles (4.1); GitHub integration and development panel to be verified |
| PM4 | Burndown and velocity | E | Planned | Jira burndown and velocity reports, reviewed at each checkpoint (2.2) |
| PM5 | Requirements coverage in Xray | E | Planned | Xray set up in I2 (SCRUM-17) |
| T1 | BDD: Gherkin scenarios automated with Cucumber | E | Partial | Cucumber runs in the build (smoke scenario); story scenarios automated from I2 |
| T2 | Unit tests for business logic | E | Partial | JUnit unit tests in the skeleton; required by the definition of done (4.1) |
| T3 | Integration tests, run separately | E | Partial | Failsafe `*IT` tests with Testcontainers, separate from Surefire unit tests |
| T4 | End-to-end tests of the web UI | E | Done | Playwright for Java in `e2e/LoginJourneyIT`, run by Failsafe in `mvn verify`; a separate workflow is planned for I4 |
| T5 | SLOs checked by a k6 load test | E | Planned | SLOs in the Product Specification report, section 4.2 |
| T6 | Test-driven development | V | Not adopted yet | |
| T7 | Pairwise testing | V | Not adopted yet | Candidate: reservation rules (bike type × user group × battery × telemetry age) |
| T8 | Automated accessibility checks | V | Not adopted yet | |
| T9 | GBFS feed contract test | V | Not adopted | No GBFS feed in the MVP |
| T10 | Further non-functional tests | V | Not adopted yet | |
| Q1 | Static analysis and coverage dashboard | E | Partial | SonarCloud analysis with the JaCoCo coverage report runs in CI; dashboard at `sonarcloud.io` once the `SONAR_TOKEN` secret is set |
| Q2 | Blocking quality gate on new code | E | Partial | SCRUM-16: the SonarCloud Quality Gate on new code runs in CI and fails the build; requiring the check before merge needs protected branches |
| Q3 | Dependency vulnerability scanning | E | Planned | |
| Q4 | Peer code review | E | Planned | One approval from another member on every PR (4.1) |
| Q5 | Contributor guidelines | E | Planned | Section 3.1 |
| Q6 | Container image scanning or added security testing | V | Not adopted yet | |
| D1 | Feature branches, protected main, merge by pull request | E | Partial | Feature branches per story in use; protection rules for `main` listed in 4.1, to be enabled |
| D2 | CI with quality gate, badge and failure notification | E | Partial | GitHub Actions on every push to `main` and on every PR: build, unit, integration, BDD, Checkstyle, SpotBugs, JaCoCo, SonarCloud with a blocking quality gate; badge in the README; merges are not yet enforced by required checks |
| D3 | Infrastructure as code | E | Partial | `docker-compose.yml` (app and db); simulator and broker to be added |
| D4 | Continuous delivery with representative data | E | Planned | Deployment to the course VM in I3 |
| D5 | Separate staging and production | V | Not adopted yet | |
| D6 | Observability with SLO alerts | V | Not adopted yet | |
| AI1 | Team AI policy and declaration of AI use | E | Planned | Section 6 |
| AI2 | Versioned agent instructions | E | Planned | `AGENTS.md` exists but is empty |
| AI3 | AI-assisted code review | E | Planned | Recorded in each PR (4.1) |
| AI4 | Specification-driven generation (≥ 2 stories) | E | Planned | SCRUM-14, first story in I2 |
| AI5 | Critical analysis of AI's contribution | E | Planned | Data collected from PR labels (4.1) |
| AI6 | Coordination of several agents | V | Not adopted yet | |
| AI7 | Agents in the CI pipeline | V | Not adopted yet | |

---

## 2 Project management

### 2.1 Assigned roles

*To be confirmed by the team.*

| Role | Team member |
|---|---|
| Team Coordinator | |
| Product Owner | |
| QA Engineer | |
| DevOps Master | |
| Developer | David Cálix, João Silva, Gabriel Riquito, Afonso Santos |

### 2.2 Backlog grooming and progress monitoring

The team works in **one-week iterations** that start on Tuesday with the checkpoint in the Práticas class. All work is tracked in the Jira project SCRUM.

| When | What | Who |
|---|---|---|
| Tuesday, checkpoint | **Review**: demo of the stories done in the iteration; the Product Owner accepts or rejects each one against its acceptance criteria. **Retrospective**: one thing to keep and one to change. The DevOps Master tags the iteration (`iter1`, `iter2`, …) and the PDFs of both reports are regenerated in `docs/`. | All |
| Tuesday, after the checkpoint | **Planning**: the team picks the next stories from the top of the backlog, by priority (Must first) and against the measured velocity; each story gets an owner; the sprint is started in Jira. | All, led by the Product Owner |
| Mid-iteration | **Sync and grooming**: progress against the burndown, blockers, and refinement of the stories planned for the next iteration (acceptance criteria, business rules, estimates). | All, about 15 minutes, online |

- **Backlog.** Epics group the stories by product area; every story has the form "As a … I want … so that …", story points, a priority (Must, Should, Could), the business rules it implements, and acceptance criteria. Must stories have Gherkin scenarios before they enter a sprint. The backlog is kept in Jira and documented in [requirements/epics-and-user-stories.md](requirements/epics-and-user-stories.md).
- **Estimation.** Story points on the Fibonacci scale (1, 2, 3, 5, 8), agreed by the whole team in planning; a story above 8 points is split.
- **Tasks that are not stories** (for example, setting up Xray or the quality gate) are Jira tasks in the sprint; they follow the same branch and pull request rules.
- **Progress.** The board shows the status of every item; the burndown is checked at the mid-iteration sync and the velocity at each planning. *Links to the board, burndown and velocity reports.*

### 2.3 Requirements coverage tracking

*To be completed when Xray is set up (SCRUM-17).*

---

## 3 Code quality management

### 3.1 Guidelines for contributors

*To be completed (Q5). These guidelines must match the agent instructions in `AGENTS.md`.* The build already enforces Checkstyle (`config/checkstyle.xml`) and SpotBugs (`config/spotbugs-exclude.xml`) in the `quality` Maven profile used by CI.

### 3.2 Code review practice

Every pull request needs **one approval from a team member other than the author** before it can be merged; the author never merges an unapproved PR, and agents never merge.

1. The author opens the PR when the branch is ready and CI is green, fills in the PR template and assigns a reviewer, rotating so that everyone reviews everyone.
2. An **AI reviewer** comments on the PR (tool to be chosen in I2). Its findings are suggestions only.
3. The **human reviewer** reads the diff and the AI findings, and decides on each finding: *accepted* (the author fixes it) or *rejected* (with a one-line reason). The decisions are recorded in the PR description, in the section provided by the template, so they can be counted for the AI analysis (AI3, AI5).
4. The reviewer approves when the checklist below is satisfied. Reviews are done within one working day.

**Review checklist**

- The change does what the story asks, and only that; the business rules of the story are enforced in the service or domain layer, not in the controller or the UI.
- Every acceptance scenario of the story is automated, and the tests fail if the rule is broken.
- Names, structure and style follow the contributor guidelines; no dead code, no commented-out code.
- Errors are handled and reported to the user in a consistent way.
- No secrets, credentials or personal data in code, tests or logs.
- Database changes are made through a new Flyway migration, never by editing an old one.
- The reviewer can explain the code; anything they cannot explain is questioned.

### 3.3 Static analysis and quality gates

*To be completed (SCRUM-16).*

### 3.4 Other rules in code inspection

*To be completed.*

---

## 4 Continuous delivery pipeline (CI/CD) and observability

### 4.1 Development workflow

#### Coding workflow

The team follows **GitHub flow**: `main` always builds and is always deployable; all work happens in short-lived branches, one per Jira item, merged through pull requests.

```mermaid
flowchart TB
    A["Jira item in the sprint<br/>To Do"] --> B["Create branch<br/>SCRUM-45-reserve-bike<br/>Jira: In Progress"]
    B --> C["Commit and push<br/>SCRUM-45 add reservation rules"]
    C --> D["CI on every push<br/>build, tests, analysis"]
    D --> E["Open pull request<br/>Jira: In Review"]
    E --> F["AI review<br/>and human review"]
    F -->|changes requested| C
    F -->|"approved, CI green,<br/>quality gate passed"| G["Squash merge to main<br/>branch deleted"]
    G --> H["Deploy from main<br/>Product Owner accepts<br/>Jira: Done"]
```

1. **Pick an item.** Take a story or task from the current sprint, assign it to yourself and move it to *In Progress*. Read its acceptance criteria and business rules first; ask the Product Owner if anything is unclear.
2. **Create a branch from an up-to-date `main`,** named with the Jira key and a short description: `SCRUM-45-reserve-bike`. One branch per Jira item; a story that is too big for one branch is split in Jira first.
3. **Commit often.** Every commit message starts with the Jira key: `SCRUM-45 reject reservations longer than the maximum`. The key in branch names and commits is what shows the development activity in Jira (PM3).
4. **Push and open the pull request, then let CI run.** CI runs on every push to `main` and on every pull request: build, unit tests, integration tests, Cucumber scenarios, Checkstyle, SpotBugs, coverage and SonarCloud analysis with the quality gate. Fix a red build before asking for review.
5. **Open a pull request** to `main`, titled with the key and the story name (`SCRUM-45 Reserve a bike for a period`), and fill in the template ([.github/pull_request_template.md](../.github/pull_request_template.md)). Move the item to *In Review*.
6. **Review** as described in 3.2: AI review first, then the human reviewer decides. The author addresses the comments with new commits on the same branch.
7. **Merge.** When the PR is approved, CI is green and the quality gate passes, the author squash-merges it; the squash commit keeps the PR title, so `main` has one commit per item, each with its Jira key. The branch is deleted.
8. **Done.** After the merge is deployed, the Product Owner checks the story against its acceptance criteria and moves it to *Done* (or reopens it with a comment).

**Branch protection rules for `main`** (set by the DevOps Master in the GitHub repository settings):

- direct pushes and force pushes are blocked, for everyone including administrators;
- a pull request is required, with at least 1 approval; new commits dismiss earlier approvals;
- the CI build and the SonarCloud quality gate must pass, and the branch must be up to date with `main`, before merging;
- all review conversations must be resolved;
- only squash merging is allowed.

**Jira board columns:** To Do → In Progress → In Review → Done. The *In Review* column is added to the board so that open PRs are visible.

**Iteration tags.** At the end of each iteration the DevOps Master tags `main` as `iter1`, `iter2`, … (and `final_v1` for the release), after exporting the current versions of both reports to PDF in `docs/`.

**AI in the workflow.** AI assistants can be used at every step above, within the team policy (section 6). The rules that apply to the workflow are:

- the author is accountable for every line in the PR, whoever or whatever wrote it, and must be able to explain it;
- every PR declares how much AI was involved, with one label: `ai:none`, `ai:assisted` (AI suggested parts, a human wrote the change) or `ai:generated` (an agent produced most of the change). These labels are the data for the AI analysis (AI5);
- for specification-driven stories (AI4), the Gherkin scenarios of the story are given to the agent, the agent works on the story's branch and opens the PR, and CI and the human review decide as for any other PR;
- agents never approve or merge pull requests, and never receive secrets or personal data.

#### Definition of done

A user story is done when all of the following hold:

1. **Acceptance criteria met.** Every Gherkin scenario of the story is automated with Cucumber and passes (checklist criteria are covered by tests of the appropriate level).
2. **Business rules tested.** Each business rule the story implements has unit tests on the service or domain logic, including the boundary values in the rule (for example, battery at 19 %, 20 % and 21 %).
3. **Integration tested.** New persistence, REST endpoints and adapters (MQTT, Stripe) are covered by integration tests (Testcontainers, WireMock), run in CI separately from the unit tests.
4. **Quality gate passed.** CI is green and the SonarCloud quality gate on new code passes: coverage from JaCoCo, no new bugs or vulnerabilities, security hotspots reviewed.
5. **Reviewed.** The PR was approved by another team member, and the decisions on the AI review findings are recorded in the PR.
6. **Documented.** The API changes are visible in the OpenAPI description; the reports are updated if the change affects requirements, architecture or practices.
7. **Traced.** The tests are linked to the story in Xray, and the story's Jira key appears in the branch, the commits and the PR.
8. **Delivered and accepted.** The change is merged to `main`, deployed, and accepted by the Product Owner.

End-to-end tests (Playwright) are required for the stories of the core user flows (finding a bike, reserving, riding, subscribing to a plan, paying a fine); the login journey currently runs in `mvn verify`, and a separate workflow is planned for I4. Load tests (k6) are required for the stories behind an SLO.

### 4.2 CI/CD pipeline and tools

*To be completed.* The current pipeline is defined in [.github/workflows/ci.yml](../.github/workflows/ci.yml).

### 4.3 System observability

*To be completed.*

### 4.4 Artifacts repository (optional)

*To be completed if adopted.*

---

## 5 Continuous testing

### 5.1 Overall testing strategy and test development practice

*To be completed.*

### 5.2 Developer-facing tests (unit, integration, API)

*To be completed.*

### 5.3 Acceptance testing

*To be completed.*

### 5.4 Non-functional testing

*To be completed.* The SLOs and the k6 test conditions are defined in the Product Specification report, section 4.2.

### 5.5 Other test techniques

*To be completed.*

### 5.6 Exploratory testing

*To be completed.*

---

## 6 AI and agents in quality engineering

### 6.1 Team policy for the use of AI

*To be completed (AI1).*

### 6.2 Declaration of AI use

*To be completed (AI1).*

| Tool or agent (and model) | Used for | How the output was verified |
|---|---|---|
| | | |

### 6.3 Agent instructions and coordination

*To be completed (AI2).*

### 6.4 Specification-driven generation

*To be completed (AI4).*

### 6.5 Agents in the CI pipeline

*To be completed if adopted (AI7).*

### 6.6 Critical analysis of AI's contribution

*To be completed by the end of the project (AI5).*

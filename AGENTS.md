# AGENTS.md

Instructions for every coding agent working in this repository. The source of truth for process is the [QA Manual](docs/QAManual.md). This file is its summary for agents and changes in the same PR as sections 3.1, 3.4, 4.1, 5 or 6.1 of the manual (QA Manual 6.3).

## Project

OmniCampus is a campus e-bike service: an operator runs a fleet of e-bikes for a university, users reserve bikes between charging terminals or rent them on plans, and the university's Mobility Office sets the rules of use. It is a Spring Boot 4 / Java 21 backend with PostgreSQL, Flyway, JWT security and a React 18 + TypeScript SPA in `frontend/` (served by Spring at `/`).

- Requirements: the Jira story (acceptance criteria in Gherkin, business rules `BR-xx` as labels) is binding. [docs/productSPECS.md](docs/productSPECS.md) holds the business rules and the **API resource table** (section 5, "API for developers"). Follow its paths and roles for every new endpoint (for example `/api/terminals`: everyone reads, operator writes; `/api/users`: admin only).
- Layout: the code is still organised by layer (`controller`, `service`, `domain`, `dto`, `repository`, `security`). The target is one package per module (`identity`, `fleet`, `reservations`, `plans`, `payments`, `maintenance`, `policy`, `analytics`), each with `api` / `application` / `domain` / `infrastructure`. Code moves to the module package when the first story of that module lands (QA Manual 3.1).

## Build and test

| Command | Use |
|---|---|
| `mvn test` | Unit tests (`*Test`, Surefire). Seconds, no Docker |
| `mvn verify` | Plus integration and Cucumber tests (`*IT`, Failsafe). Needs Docker (Testcontainers) |
| `mvn verify -Dit.test=XxxIT -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false` | One IT class while iterating |
| `mvn verify -Pe2e` | Only the Playwright journeys and accessibility checks (`e2e` package), which the build leaves out. Build the SPA first. Run it when a PR changes a page of the SPA |
| `mvn -B verify -Pquality` | What CI runs: unit, integration and Cucumber tests plus Checkstyle, SpotBugs and JaCoCo (80 % lines / 70 % branches). **Run it before opening or updating a PR** |
| `trivy fs --offline-scan --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed --skip-dirs target --skip-dirs simulator/target --skip-dirs frontend/node_modules .` | The CI dependency scan (after a Maven build, so the POMs resolve offline). A finding is fixed by upgrading, never silenced; an accepted risk goes in `.trivyignore` with its reason and needs the reviewer's agreement |
| `cd frontend && npm ci --ignore-scripts && npm run build` | Type-check and build the SPA |

## Code rules (QA Manual 3.1, enforced by review and the `quality` profile)

- **Spring Boot 4 APIs.** Check annotations and packages against the Boot 4 docs; many moved from Boot 3 (for example `org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`, `spring-boot-starter-webmvc`).
- **Thin controllers:** validate the DTO, call one service method. Business rules live in services and domain classes.
- **DTOs are records** with Bean Validation. Entities are never returned by the API.
- **Constructor injection** into `private final` fields.
- **Errors are RFC 9457 Problem Details.** Services throw a domain exception (preferred in new code) or, until the module packages exist, a `ResponseStatusException`; `ApiExceptionHandler` (`@RestControllerAdvice`) renders it. Controllers never build error responses. The message matches the acceptance-criteria wording exactly (`"email already in use"`, `"invalid credentials"`).
- **Time** comes from an injected `java.time.Clock`. **Money** is `BigDecimal` EUR. **Rule values** are configuration, never literals in the code; they move to the `policy` module (BR-33) when it is created.
- **Schema changes** only in a new Flyway migration `V<n>__<description>.sql`. A merged migration is never edited. Any database constraint a rule relies on (for example unique names) is a real constraint in the migration, tested against PostgreSQL.
- **Secrets and personal data** never appear in code, tests, configuration or logs; secrets come from environment variables. Logs carry user ids, never emails, names or priority claims (QA Manual 3.1, 3.4).
- Style: Google Java Style with 4-space indent and 140 columns; no wildcard imports, braces always, methods ≤ 80 lines. A new Checkstyle/SpotBugs/Sonar suppression needs a written reason the reviewer agrees with.

## Frontend rules (QA Manual 3.1, 3.4)

- React 18 with TypeScript in strict mode; `npm run lint` must pass. Function components with hooks.
- All API calls go through one module that adds the bearer token and handles Problem Details errors.
- Every interactive element is reachable by keyboard and has an accessible name; information is never given by colour alone.

## Security model

- Roles (`domain/Role`): `END_USER, OPERATOR, TECHNICIAN, CLIENT_MANAGER, ADMIN`. The JWT carries the bare name and authorities are `ROLE_<name>`, so use `hasRole("OPERATOR")`, never `hasRole("ROLE_OPERATOR")`.
- Areas by URL prefix: `/api/operator/**` OPERATOR, TECHNICIAN, ADMIN; `/api/client/**` CLIENT_MANAGER, ADMIN; `/api/admin/**` ADMIN; `/api/user/**` END_USER, ADMIN. Resource paths from the spec table (for example `/api/terminals`) get method-specific matchers in `SecurityConfig`.
- Anonymous → **401**, wrong role → **403**, another user's data → **403** (ADMIN excepted). Every new endpoint gets tests for all three plus the allowed roles.
- A specific business rule beats the role set of its area: priority claims (`/api/client/priority-claims/**`) are visible only to the user and the client manager (BR-03), so their matcher allows `CLIENT_MANAGER` alone and sits **before** `/api/client/**`; an admin gets **403** there. Do the same for any rule that narrows an area.

## Tests (QA Manual 5.2, 5.3)

- Work test-first: write the test for one acceptance scenario, watch it fail for the expected reason, then write the minimum code. Commit the failing test first (`SCRUM-<key> test: <behaviour>`), so the history is evidence of test-first work (QA Manual 5.1). Before committing the implementation, break the rule in the code once and confirm the test goes red.
- **Every Gherkin scenario of the story is automated with Cucumber.** Put a `.feature` file under `src/test/resources/pt/ua/tqs/omnicampus/bdd/<module>/` tagged `@SCRUM-<key>`, with steps in `pt.ua.tqs.omnicampus.bdd.steps`. The steps act only through the REST API (`CucumberSpringConfig`, random port). This is part of the definition of done; JUnit ITs alone do not satisfy it. The allowed exceptions (QA Manual 5.3): `FleetFixture` writes the first admin with the user repository, because only an admin gives a role (every other account registers, and that admin gives it its role through the API), and signs the tokens of its users instead of logging them in; `RegistrationSteps` deletes the account that must not exist yet; `FleetFixture.emptyWaitingList` and `noFreePlanBike` end the requests and offers, and take out of service the plan bikes, that other tests leave in the shared database, because only the applicant can withdraw a request and no endpoint lists everyone's; `PolicySteps` deletes the rule changes, which the API keeps as a record; `AvailabilitySteps` sets bike states, and `UnpaidFinesSteps` a fine that becomes unpaid during a ride. Do not add others: a scenario cleans up what it created through the API, as `OfferSteps` does.
- Integration tests extend `AbstractOmniCampusIT`. One PostgreSQL container is shared by the whole run and data persists between classes, so each test creates its own data with unique values and never depends on test order.
- One behaviour per test, with a `@DisplayName`, given/when/then, and AssertJ. Rule tables become `@ParameterizedTest` + `@CsvSource` with the boundary values. Mock only at port or module boundaries.
- Test data is synthetic and uses the `uvs.example` email domain (allowed for registration in the test profile).

## Git and pull requests (QA Manual 4.1)

- One branch per Jira item, from an up-to-date `main`: `SCRUM-<key>-<short-description>`.
- Commits are small and frequent, one step of the story each. The message is `SCRUM-<key> <lowercase imperative summary>`, plus a short body explaining why.
- PR title `SCRUM-<key> <story title>`, opened as a draft at the first push, filled in from `.github/pull_request_template.md`, with exactly one label: `ai:none`, `ai:assisted` or `ai:generated`. PRs stay small (about 400 changed lines). PRs are merged with a merge commit.
- The item's key must be in the branch name: the GitHub for Jira app moves an item to Done when a merged PR's source branch contains its key, and only links (never transitions) the other keys it finds in the commits, title or body.
- Definition of done (QA Manual 4.1): Cucumber scenarios pass, business rules unit-tested with boundaries, integration and authorization tests, `-Pquality` and the SonarCloud gate green, reviewed, OpenAPI up to date (`@Tag` and `@Operation` on every endpoint, checked by `OpenApiDocsIT`), Jira key in the branch, commits and PR.

## Hard limits (QA Manual 6.1)

Agents never approve or merge PRs, push to `main`, force-push a shared branch, or change repository settings, secrets or protection rules. Agents never send secrets, tokens, `.env` contents or personal data to any service. Expected test values change only when the requirement changed, never to make the build pass. A new dependency is checked to exist, be maintained and have a compatible licence before it is added.

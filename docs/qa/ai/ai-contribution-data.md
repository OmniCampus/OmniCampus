# Data for the critical analysis of AI (AI3 and AI5)

Collected on 2026-12-17 from the pull requests, the CI runs and Jira, for sections 3.2 and 6.6 of the [QA Manual](../../QAManual.md). It holds the numbers only: the conclusions belong to the team. Each finding, with its category, decision and evidence, is in [ai-review-findings.csv](ai-review-findings.csv).

## 1. How much of the merged work was produced by AI?

86 merged pull requests, without the 5 from Dependabot:

| Label | Pull requests | Share |
|---|---|---|
| `ai:generated` | 73 | 85 % |
| `ai:assisted` | 8 | 9 % |
| `ai:none` | 0 | 0 % |
| No label (#2, #3, #4, #15, #28) | 5 | 6 % |

## 2. Were the AI reviews useful?

### Findings

| Where the finding is | Pull requests | Findings | Accepted | Rejected | Deferred | No decision recorded |
|---|---|---|---|---|---|---|
| In the *AI review findings* table | 10 | 82 | 59 | 16 | 7 | 0 |
| In a review declared as AI or automated, not in the table | 11 | 94 | 50 | 2 | 5 | 37 |
| **Declared, total** | **19** | **176** | **109** | **18** | **12** | **37** |
| In a review drafted with AI and not declared (see *To correct*) | 12 | 29 | 25 | 1 | 0 | 3 |

#59 and #60 are in the first two rows: their second review round is not in the table. For findings outside the tables, *accepted* means that a commit, a reply or a later review shows the fix.

Declared findings by category:

| Category | Findings | Accepted | Rejected | Deferred | No decision recorded |
|---|---|---|---|---|---|
| Correctness | 49 | 32 | 1 | 0 | 16 |
| Scope and spec | 37 | 15 | 5 | 9 | 8 |
| Tests | 31 | 28 | 2 | 0 | 1 |
| Structure and standards | 26 | 21 | 3 | 1 | 1 |
| Process and docs | 26 | 8 | 7 | 2 | 9 |
| Security | 7 | 5 | 0 | 0 | 2 |

Examples:

- accepted, correctness: staff with a verified distance got the wrong priority tier ([#30](https://github.com/OmniCampus/OmniCampus/pull/30), BR-16);
- accepted, security: a card number typed without separators was accepted as a token ([#60](https://github.com/OmniCampus/OmniCampus/pull/60));
- rejected, process: the size of the pull request, on [#6](https://github.com/OmniCampus/OmniCampus/pull/6), [#7](https://github.com/OmniCampus/OmniCampus/pull/7) and [#8](https://github.com/OmniCampus/OmniCampus/pull/8).

### State of the table in the 81 merged `ai:*` pull requests

As it was when the data was collected. The tables of #54, #55, #56 and #58, counted here as empty, were filled in later the same day with the outcomes in the CSV.

| State | Count | Pull requests |
|---|---|---|
| Filled in with findings | 10 | #6, #7, #8, #29, #30, #57, #59, #60, #94, #109 |
| Filled in with human findings only | 1 | #73 |
| Says that no separate AI review was run | 12 | #96 to #103, #105 to #108 |
| Pending or TODO | 7 | #5, #75, #76, #77, #78, #88, #95 |
| Empty | 48 | all the others |
| No such section | 3 | #9, #12, #74 |

## 3. Did AI output need rework?

| | `ai:generated` (73) | `ai:assisted` (8) |
|---|---|---|
| With at least one review | 66 | 8 |
| With changes requested | 37 | 0 |
| Reviews submitted | 127 | 10 |
| With commits written after the first review | 44 | 4 |
| Commits written after the first review | 162 | 6 |
| Median size (lines added and removed) | 648 | 340 |
| Over the guide of 400 lines | 49 | 2 |

- *Changes requested* includes the 8 reviews later marked as dismissed (#79, #80, #81, #83 to #87), whose text asks for fixes.
- Merge commits, and commits already counted in an earlier merged pull request, are left out.
- Merged without a review on GitHub: #9, #26, #27, #50, #52, #90, #91.
- Jira has no item with the label `ai-defect` and none of type Bug, so bugs traced to AI output cannot be counted.

## 4. Did AI output pass the gates?

CI runs of the merged pull requests:

| | `ai:generated` (73) | `ai:assisted` (8) |
|---|---|---|
| Finished runs | 285 | 16 |
| Failed runs | 55 (19 %) | 1 (6 %) |
| Pull requests with at least one failed run | 25 | 1 |

Causes of the 60 failed jobs in those 56 runs, read from the logs (a run started again has more than one):

| Cause | Failed jobs | Pull requests |
|---|---|---|
| Failing tests | 36 | #59, #61, #67, #68, #75 to #81, #83 to #87 |
| SonarCloud quality gate | 8 | #6, #31, #32, #61, #63, #68, #100 |
| SpotBugs | 6 | #5, #6, #7, #8 |
| Compilation | 5 | #56, #75, #76, #77, #78 |
| Frontend build or tests | 2 | #76 |
| Checkstyle | 1 | #68 |
| Vulnerable dependency | 1 | #75 |
| Vulnerable base image | 1 | #72 (`ai:assisted`) |

- 26 of the 36 test failures include `PlanPaymentIT`, on 12 pull requests. [#82](https://github.com/OmniCampus/OmniCampus/pull/82) fixed that test, which counted rows of the shared test database.
- #5 to #8 were stacked, so one SpotBugs problem turned several of them red.

## 5. What did specification-driven generation give?

The corrections of SCRUM-81 and SCRUM-45 are in section 6.4 of the QA Manual.

## To correct before closing AI3

1. **Undeclared AI-drafted reviews.** The reviews of #74, #94, #96 to #103 and #105 to #108 posted from Gabriel Riquito's account were drafted with an AI agent. Twelve of those descriptions say "No separate AI review was run on this pull request", which is not right. The findings of #94 are already in its table. *Corrected later:* the reviewer declared these reviews in section 6.2 of the QA Manual, together with those of #5 to #8, #16 to #25, #51, #118 and #119, also drafted with AI and not declared: 31 pull requests in all. The CSV does not count the findings of those 17 reviews.
2. **#12 was merged with its AI review unanswered.** When the data was collected, none of its 14 findings had a reply, and the simulator's main code had not changed since. Three were marked important: a fleet file with missing fields loads with zeros, extra bikes ride forever when there are more bikes than docks, and an MQTT publish can block the simulator. *Corrected later:* [#127](https://github.com/OmniCampus/OmniCampus/pull/127) gives a decision on each finding and fixes the simulator; one is still open, the `@manual` scenario. The CSV keeps them as they were.
3. **#54, #55, #56 and #58** were filled in after the merge, from the commits and the replies. Their author still has to confirm the decisions, above all the 7 rows marked *to confirm by the author* (4 in #54 and 3 in #56). *Corrected later:* on 2026-12-22 the author confirmed the tables and decided the 7 rows, and the 3 findings of the second round of #60, his too. The CSV keeps them as they were when the data was collected.

   | Pull request | Finding | Decision | Reason |
   |---|---|---|---|
   | #54 | An admin gets 403 when cancelling, against the ADMIN exception | rejected | Cancelling is an act of the reservation's user (BR-09); the ADMIN exception covers reading another user's data, so the test keeps 403 |
   | #54 | The no-show fine (BR-21) is not delivered | deferred | Left to its own story, delivered by SCRUM-59 ([#67](https://github.com/OmniCampus/OmniCampus/pull/67)) |
   | #54 | Second expiry path inside reserve and confirmedOf | rejected | Kept on purpose: an overdue reservation expires when it is read, so the answer never waits for the no-show job (`ReservationService.confirmedOf`) |
   | #54 | 888 changed lines | rejected | Not split: cancel and no-show share the user's lock and were reviewed together |
   | #56 | 505 changed lines | rejected | Not split: one story with its API, web UI and scenarios |
   | #56 | The chosen start is listed at 0 m | rejected | The chosen terminal may itself have the bike, so it comes first, at 0 m |
   | #56 | type with need=DOCK is refused | rejected | A bike type says nothing about a free dock, so the request is refused as contradictory (`NearestTerminals.needFor`) |
   | #60 | Duplicate detection of the simulated gateway is in memory | rejected | The simulated gateway is a test double; the deployed application uses Stripe, which detects a repeated charge by its idempotency key (Product Specification 1.2) |
   | #60 | The retry deadline abandons the wait, not the call | rejected | A call without an answer is never repeated: the sweep asks the gateway for its status under the same idempotency key (`PaymentGateway.status`), so it is never charged twice |
   | #60 | About 1900 changed lines | rejected | Not split: payment, retries and reconciliation of one story, reviewed in two rounds |

## Limits

- The categories were assigned while collecting the data, by an AI agent; the team should check them.
- An *accepted* finding counts the decision, not its value: some needed only a note in the documentation.
- Other reviews may also have been drafted with AI. Only the ones that say so, and those of point 1, are counted.
- The 13 findings of #13 and #14 were not followed: both were closed and merged through another branch.
- A run that failed and then passed when started again counts as passed.
- The pull requests differ in size and kind, and there is no `ai:none` group, so the labels cannot be compared as if the AI were the only difference.

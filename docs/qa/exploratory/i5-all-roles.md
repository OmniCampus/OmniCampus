# Exploratory session: all roles on the deployed application

| | |
|---|---|
| **Iteration** | I5, 2026-12-17 |
| **Charter** | Explore the deployed application with the demo personas and synthetic accounts of every role, to discover state, UI and rule bugs before the presentation |
| **Who** | AI agents started by Afonso Santos, who published the notes ([PR #121](https://github.com/OmniCampus/OmniCampus/pull/121)) |
| **Original notes** | [Comment on PR #121](https://github.com/OmniCampus/OmniCampus/pull/121#issuecomment-7819579808) |

## What was tried

- Login and navigation of each role; registration with the student or staff group.
- Terminal list, details and docks; reserving, starting a ride and cancelling.
- Plans: subscribing, the payment card, closing early and renewing; joining the waiting list and receiving an offer.
- Listing and paying fines; tickets and the technician's work list.

## Problems found

All were fixed in PR #121, each with a regression test.

| # | Problem | Rule | Regression test |
|---|---|---|---|
| 1 | A plan 30 days late kept its deposit held and its capped fine unpaid | BR-20 | `LateReturnIT` |
| 2 | The cap of the late-return fine followed the current deposit rule, not the deposit the plan had paid | BR-20, BR-33 | `LateReturnIT` |
| 3 | A late no-show was recorded after the check of unpaid fines, so a new request could pass | BR-09, BR-21, BR-23 | `NoShowFineIT` |
| 4 | Starting a ride on a plan that had ended answered 500 | BR-13 | `PlanIT` |
| 5 | Telemetry could dock a bike in use, or move a reserved bike from its terminal | BR-09, BR-13, BR-26 | `RideIT` |
| 6 | A plan bike with an open maintenance ticket became available when its plan was released | BR-26 | `BikeMaintenanceTest` |
| 7 | An open offer was missing from the user's dashboard | BR-14, BR-18 | `ActivityIT`, `ActivityServiceTest` |
| 8 | The registration page had no student or staff group | BR-04, BR-16 | `RegisterPage.test.tsx` |
| 9 | The occupied docks did not count the bike types hidden from the user | BR-02, BR-05 | `TerminalDetails.test.tsx` |

## Left open in that session

- The money list of the dashboard showed only fines, not payments and refunds (US-28).
- The fines in the business KPIs do not count the contested ones.
- The synthetic accounts, terminal and bike created on the VM had still to be removed.

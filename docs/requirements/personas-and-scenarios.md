# Personas and scenarios

Input for section 2.2 of the Product Specification report (Jira item SCRUM-6). The stories derived from these scenarios are in [epics-and-user-stories.md](epics-and-user-stories.md).

## Context of the concretization

OmniCampus is a **campus e-bike service**. All names are fictional.

| Element | In OmniCampus |
|---|---|
| Institutional client | University of Vale Sereno (UVS), through its Mobility Office |
| Operator | Rodavia Mobility, which owns and maintains the fleet under a contract with an SLA |
| End users | Students and staff of UVS, identified by an `@uvs.example` email |
| Terminals | Bike stations with charging docks: Library, Engineering, Residences, Sports Complex, Train Station |
| Usage models | **Short reservations** (a bike for up to 2 hours, between terminals) and **rental plans** (a bike reserved for one user for one month, a semester or a year) |
| Vehicles | E-bikes, cargo e-bikes and adapted bikes |
| Distinctive business logic | Waiting list with priority rules for rental plans; charging at terminals and a battery threshold; fines for overtime, late return, repeated no-shows and damage |

## Personas

### Inês Carvalho, student (end user, rental plan)

Inês is 20 and in the second year of Biology. She rents a room 4 km from campus because rooms nearby are too expensive, and she has a social support grant. The bus runs every 40 minutes and stops at 20:00, which does not fit lab sessions that end late. She is comfortable with apps but watches every euro: an unexpected charge is a real problem for her.

- **Goals:** a bike of her own for the whole semester at a cost she can predict; to know where she stands in the waiting list rather than being left guessing.
- **Frustrations:** opaque allocation ("who gets the bikes?"), deposits that take months to come back, fines she was not warned about.
- **What she needs from the product:** a fair and visible waiting list, a clear plan end date and deposit, warnings before deadlines.

### Tomás Ribeiro, researcher (end user, short reservations)

Tomás is 34, a postdoctoral researcher in the Engineering department. He comes by train and moves several times a day between the station, his lab and the library; now and then he carries equipment between buildings. He does not want a bike of his own to look after. He is impatient: if finding a bike takes more than a minute, he walks.

- **Goals:** see on the map where there is a bike, ride ten minutes, dock it and forget about it; reserve ahead when he has a train to catch.
- **Frustrations:** arriving at a terminal to find no bike, or only bikes with a flat battery; arriving at a full terminal and not being able to return the bike.
- **What he needs from the product:** a trustworthy map with bikes, battery and free docks per terminal; quick reservation and immediate use; another terminal suggested when one is full.

### Sofia Martins, fleet operations manager (service operator)

Sofia is 41 and runs the UVS contract for Rodavia Mobility from a small office at the Residences terminal. She is responsible for 120 bikes and for the SLA figures the university sees every month. Her day is triage: which bikes are down, which terminals are empty, which docks stopped charging, which tickets are about to breach. In her previous contract she used a spreadsheet and a group chat and lost track of repairs.

- **Goals:** keep availability above the contractual 90 %; never be surprised by an SLA breach; get plan bikes back on time for the next person in the waiting list.
- **Frustrations:** finding out about a broken bike from an angry user; disputes about damage with no record of who had the bike.
- **What she needs from the product:** one dashboard with fleet and terminal state and tickets ordered by deadline, automatic tickets from faults, a record of who had each bike.

### Bruno Matias, field technician (operator role)

Bruno is 27 and repairs bikes for Rodavia, going from terminal to terminal with a cargo trike of parts. He works with his phone in one hand, often outdoors and with gloves, so he wants few taps and no typing.

- **Goals:** know what to fix next and where; close a job in seconds and put the bike back in service.
- **Frustrations:** tickets with no detail ("bike broken"); bikes that stay blocked after he fixed them because nobody updated the system.
- **What he needs from the product:** a work list ordered by deadline, the fault code and the user's report in the ticket, a one-step close that returns the bike to service.

### Helena Duarte, head of the Mobility Office (client manager)

Helena is 52 and coordinates the sustainable mobility plan of UVS. She negotiated the contract with Rodavia and answers to the rectorate for its results: how many car trips were replaced, whether the money is well spent, whether rental plans go to those who need them most. She is not technical, but she is rigorous with numbers and wants to see where they come from.

- **Goals:** set the rules of use, plan prices and fines according to university policy; verify priority claims; check the SLA independently of the operator's own reports.
- **Frustrations:** having to ask the operator for every figure; rules that exist only in a PDF and are applied inconsistently.
- **What she needs from the product:** a backoffice where she sets the rules herself, a queue of priority claims to verify, KPIs computed from recorded activity, an audit trail of rule changes.

### Secondary actor: platform admin

Nuno Pires, from the university's IT services, creates the accounts of operator and client staff, assigns roles and disables accounts when needed. He has no role in the business rules, so no full persona is developed for him.

## Scenarios

### S1: Inês gets a bike for the semester through the waiting list

In early February, Inês opens OmniCampus and asks for a semester plan with an e-bike. There are 60 plan bikes and all are taken, so she joins the waiting list. In her profile she had declared her social support grant and her address 4 km away; Helena verified the grant the week before, so Inês is in priority tier 1 and the app shows her in position 9.

Ten days later, a student ends a month plan early and his bike is inspected and released. Inês is now first for an e-bike and receives an offer valid for 48 hours. She accepts it that evening and pays 60 EUR for the plan and a 50 EUR refundable deposit. The next morning she takes her bike at the Residences terminal. Until the end of the semester the bike is hers: when she docks it at the Library terminal to charge during class, nobody else can take it.

A colleague with no priority criterion who asked on the same day is still waiting. Another applicant ignored his offer for two days, lost it, and the bike went to the next person in the list.

*Core value:* fair and transparent allocation of a scarce resource. *Stories:* US-24, US-25, US-27, US-11, US-14, US-15, US-16, US-12, US-46.

### S2: Tomás rides between terminals and comes back late

Tomás arrives by train at 08:50 with a meeting at the library at 09:10. The map shows four e-bikes at the Train Station terminal; one of them is greyed out as charging, at 12 %. He starts an immediate use, rides to the Library terminal and docks there: 11 minutes, no fine.

In the afternoon he reserves a cargo bike from 15:00 to 16:30 to take a spectrometer to another building. The meeting drags on and at 17:05 he reaches the Engineering terminal, which is full. The app refuses the return and points him to the Library terminal, 200 metres away, where he docks at 17:10. He is 40 minutes over his period: three started blocks of 15 minutes, a 1.50 EUR overtime fine charged to his card, which he sees in his dashboard next to the ride.

*Core value:* dependable short trips with charged bikes, and rules that keep shared bikes circulating. *Stories:* US-01, US-02, US-03, US-10, US-06, US-05, US-07, US-04, US-17, US-21, US-28.

### S3: Terminals keep the fleet charged and faults are fixed within the SLA

During the night all bikes docked at the terminals charge; by 08:00 the map shows most of them above 80 %. At the Sports Complex terminal one dock has not charged its bike for an hour, and it is flagged on Sofia's dashboard.

On Tuesday at 10:20, a bike docked at the same terminal reports a brake fault through telemetry. The platform opens a high-severity ticket with a deadline of 18:20 and takes the bike out of service; nobody had to complain. Sofia sees both problems on her dashboard and assigns them to Bruno. He replaces the brake pads, closes the ticket from his phone at 12:05 and the bike goes back to the map; the time to repair, 1 h 45, is recorded. He then repairs the dock.

*Core value:* charging and maintenance managed against the SLA, driven by telemetry. *Stories:* US-40, US-41, US-09, US-42, US-36, US-37, US-38, US-33, US-39.

### S4: The semester ends and fines are applied

Inês's semester plan ends on 5 February. She has an exam on the 6th and docks the bike on the 8th, three days late. The platform takes a 6 EUR late-return fine (3 days at 2 EUR) from the deposit and refunds the remaining 44 EUR; both movements appear in her dashboard the same day. The bike is inspected and offered to the next person in the waiting list.

Another student reserved bikes for the morning rush three times in two weeks and never showed up. After the second no-show he was warned; the third one cost him a 2 EUR fine. His card was declined, so the fine stayed unpaid and the app refused his next reservation until he paid it. A third student had a fine for damage that he thought was wrong; he contested it and Helena cancelled it after checking the bike's history.

*Core value:* fines applied automatically, predictably and with a way to contest them. *Stories:* US-13, US-18, US-08, US-19, US-21, US-22, US-20, US-23.

### S5: Helena tunes the rules and checks the contract

In the monthly review, Helena opens the KPI page. Availability was 93 %, above the 90 % target, and 96 % of tickets were closed within the SLA. But the waiting list for semester plans has 40 people in tier 1 and 2, while at the Train Station terminal short-reservation bikes are scarce between 08:00 and 10:00.

She lowers the maximum short reservation from 120 to 90 minutes, restricts cargo bikes to staff, as decided by the rectorate, and raises the price of the year plan for next September. The changes apply from that moment to new reservations and plans and are recorded with her name. She also asks Sofia to move six bikes from short reservations to rental plans.

*Core value:* the client controls the policy and verifies the service with data. *Stories:* US-44, US-43, US-45, US-34.

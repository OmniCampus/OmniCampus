@SCRUM-79
Feature: SCRUM-79 SLA at risk and breached

  # BR-30: a ticket with less than 25 % of its SLA time left is AT_RISK; a ticket past its deadline is BREACHED and
  # stays so. A closed ticket is judged at its closing. A HIGH ticket opened at 10:00 is due at 18:00 (BR-29), so it
  # is at risk after 16:00.

  @SCRUM-996
  Scenario Outline: The flag follows the time left
    Given a "HIGH" ticket opened at 2026-12-14 10:00
    When the operator reads it at <time>
    Then the ticket is flagged "<flag>"

    Examples:
      | time             | flag     |
      | 2026-12-14 16:00 | ON_TRACK |
      | 2026-12-14 16:01 | AT_RISK  |
      | 2026-12-14 18:00 | AT_RISK  |
      | 2026-12-14 18:01 | BREACHED |

  @SCRUM-999
  Scenario: A breached ticket stays breached after it is closed
    Given a "HIGH" ticket opened at 2026-12-14 10:00
    And the technician closes it at 2026-12-14 19:00
    When the operator reads it at 2026-12-16 09:00
    Then the ticket is flagged "BREACHED"

  @SCRUM-998
  Scenario Outline: A ticket closed in time keeps the flag it had at its closing
    Given a "HIGH" ticket opened at 2026-12-14 10:00
    And the technician closes it at <closing>
    When the operator reads it at 2026-12-16 09:00
    Then the ticket is flagged "<flag>"

    Examples:
      | closing          | flag     |
      | 2026-12-14 16:00 | ON_TRACK |
      | 2026-12-14 17:59 | AT_RISK  |

  @SCRUM-997
  Scenario: At-risk and breached tickets come first in the operator's queue
    Given a NORMAL ticket, an at-risk HIGH ticket and a breached HIGH ticket
    When the operator opens the ticket queue
    Then the breached ticket comes first, then the at-risk one, then the one on track

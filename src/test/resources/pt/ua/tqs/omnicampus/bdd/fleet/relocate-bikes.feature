@SCRUM-74
Feature: SCRUM-74 Relocate bikes between terminals

  # BR-28: only AVAILABLE or MAINTENANCE bikes can be relocated; a bike in transit cannot be reserved.
  # BR-05: a bike can only be docked at an active terminal with a free dock. "I" am the operator.

  @SCRUM-934
  Scenario Outline: Only bikes AVAILABLE or in MAINTENANCE can be relocated
    Given a short-use bike at "Library" that is <state>
    When I relocate it to "Rectorate"
    Then the relocation is <outcome>

    Examples:
      | state       | outcome                                                       |
      | AVAILABLE   | started                                                       |
      | MAINTENANCE | started                                                       |
      | RESERVED    | refused with "only AVAILABLE or MAINTENANCE bikes can be relocated" |
      | IN_USE      | refused with "only AVAILABLE or MAINTENANCE bikes can be relocated" |

  @SCRUM-937
  Scenario: Relocation to a terminal with no free dock is rejected
    Given the terminal "Small" has 1 dock and it holds a bike
    And a short-use bike at "Library" that is AVAILABLE
    When I relocate it to "Small"
    Then the relocation is refused with "terminal is full"

  @SCRUM-935
  Scenario: A bike in transit cannot be reserved until its arrival is confirmed
    Given a short-use bike at "Library" that is AVAILABLE
    When I relocate it to "Rectorate"
    Then a user cannot reserve it
    When I confirm its arrival
    Then it is docked at "Rectorate"
    And a user can reserve it

  @SCRUM-936
  Scenario: The relocation is recorded in the bike history
    Given a short-use bike at "Library" that is AVAILABLE
    When I relocate it to "Rectorate"
    And I confirm its arrival
    Then the bike history shows a relocation from "Library" to "Rectorate" started by me

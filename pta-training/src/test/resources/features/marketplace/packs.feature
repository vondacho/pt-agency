Feature: Packs of exercises

  Scenario: Seen before buying
    When Lucia looks at Fabien's pack
    Then she sees the names of its exercises, not how to do them

  Scenario: Bought by another business
    When Lucia has paid for Fabien's pack
    Then its exercises are in her library, read only
    And Fabien sees that she bought it

  Scenario: Bought by a client
    When Camille has paid for Lucia's pack
    Then she opens its exercises
    And she keeps them when Lucia takes them out of the pack

  Scenario: Withdrawn
    Given Lucia bought Fabien's pack
    When Fabien withdraws it
    Then no one else can find it, and Lucia keeps its exercises

  Scenario: A sold exercise stays
    Given Lucia bought Fabien's pack
    When Fabien removes one of its exercises
    Then it is refused: he can make it private instead
    And Lucia still has it

  Scenario: On offer, so still for sale
    Given Fabien's pack is on offer
    When he makes one of its exercises private, or removes it
    Then it is refused until he takes it out of the pack or withdraws the pack

  Scenario: Always possible to withdraw
    Given an exercise of Fabien's pack is no longer for sale
    When he withdraws the pack
    Then it is withdrawn

  Scenario: Emptied before it was paid
    Given every exercise of a pack is gone from the library
    When a payment for it arrives
    Then it is refused for good, so that the payment is refunded

  Scenario Outline: Refused
    When Fabien puts on offer a pack with <mistake>
    Then it is refused, and he is told why

    Examples:
      | mistake                    |
      | no exercise                |
      | no price                   |
      | a price of zero            |
      | an exercise not for sale   |

  Scenario: Not one's own
    When Fabien tries to buy his own pack
    Then it is refused

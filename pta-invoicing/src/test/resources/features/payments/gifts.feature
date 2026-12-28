Feature: Paying for a gift

  Scenario: The link leaves once it is paid
    Given Alice went to pay for a pass offered to Nora
    Then Nora's link has not left
    When Alice's payment is received
    Then Nora's link leaves, once

  Scenario: Only the giver pays for it
    Given Alice offers a pass to Nora
    When Bob wants to pay for it
    Then he is told there is no such gift

  Scenario: The gift was cancelled meanwhile
    Given Alice went to pay for a pass offered to Nora
    But the gift was cancelled
    When Alice's payment is received
    Then her payment is refunded

  Scenario: The owner takes back a gift not used yet
    Given Alice paid for a pass offered to Nora
    When the owner takes it back
    Then the gift is cancelled
    And Alice's payment is refunded

  Scenario: A gift already used stays paid
    Given Nora used the pass Alice paid for
    When the owner wants to take it back
    Then it is refused, as it was used
    And Alice's payment is not refunded

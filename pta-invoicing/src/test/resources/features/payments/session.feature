Feature: A session paid when booked

  Scenario: The payment books the session
    Given Bob went to pay for a personal training
    When his payment is received
    Then his session is booked

  Scenario: He gives up
    Given Bob went to pay for a personal training
    When he leaves without paying
    Then the slot is free again

  Scenario: The slot was lost meanwhile
    Given Bob went to pay for a personal training
    But someone else got the slot
    When his payment is received
    Then his payment is refunded

  Scenario: The session is cancelled in time
    Given Bob paid for a personal training
    When its cancellation is announced twice
    Then his payment is refunded, once

  Scenario: Stripe is down for hours when the session is cancelled
    Given Bob paid for a personal training
    And Stripe does not answer
    When its cancellation is announced
    Then the business reads that his payment is being refunded
    And his payment is refunded, once, when Stripe answers again

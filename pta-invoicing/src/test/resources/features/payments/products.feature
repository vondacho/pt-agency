Feature: Products collected at the studio

  Scenario: A paid product waits at the studio
    Given Alice went to pay for a bottle
    Then the studio has nothing to hand over
    When her payment is received
    Then the bottle waits for her at the studio

  Scenario: It is handed over once
    Given Alice's bottle waits at the studio
    When it is handed over to her twice
    Then the first time is kept
    And it waits no more

  Scenario: A product sold out while being paid
    Given Alice went to pay for a bottle
    But bottles are sold out meanwhile
    When her payment is received
    Then the bottle waits for her at the studio

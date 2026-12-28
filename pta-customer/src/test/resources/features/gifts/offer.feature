@gifts
Feature: Offering a pass or a subscription

  Clients pay for what they offer, the owner does not. Who receives it uses a link sent by e-mail.

  Scenario: The link leaves once it is paid
    Given Alice offers Carol a pass
    And Carol receives nothing
    When Alice's payment is received
    Then Carol receives one link

  Scenario: The payment is announced twice
    Given Alice offers Carol a pass
    When Alice's payment is received
    And the same payment is announced again
    Then Carol receives one link

  Scenario: The owner's gift is free
    When the owner offers Carol a pass
    Then Carol receives one link

  Scenario: Carol uses her gift
    Given the owner offers Carol a pass
    When Carol uses it
    Then Carol has 10 sessions to use from today on her new pass

  Scenario: It follows the subscription already held
    Given Bob has a subscription until 30 June
    When he uses a gift of the same subscription
    Then the gift starts on 1 July

  Scenario: Only the owner takes back a gift that is paid
    Given Alice offers Carol a pass
    And Alice's payment is received
    When Alice cancels her gift
    Then it is refused
    But the owner can cancel it

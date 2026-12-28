Feature: Offers between businesses

  Scenario: A product is offered to businesses
    Given Lucia offers her bottle to businesses at 16 francs
    Then Fabien sees it at 16 francs, sold by Lucia
    But Lucia does not see it among the offers made to her

  Scenario: Offered to businesses only
    Given Lucia offers a crate of bottles to businesses only
    Then Fabien sees it
    But it is marked as not for her clients

  Scenario: What a digital product holds is told, not given
    Given Lucia offers a warm-up video to businesses
    Then Fabien sees the video's title, but not its address

  Scenario: Nothing to open yet
    Given Lucia offers a digital product that holds nothing
    Then Fabien does not see it

  Scenario: No longer on sale
    Given Lucia offers a product whose sale has ended
    Then Fabien does not see it

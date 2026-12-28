Feature: Offers between businesses

  Scenario: A product is offered to businesses
    Given Luisa offers her bottle to businesses at 16 francs
    Then François sees it at 16 francs, sold by Luisa
    But Luisa does not see it among the offers made to her

  Scenario: Offered to businesses only
    Given Luisa offers a crate of bottles to businesses only
    Then François sees it
    But it is marked as not for her clients

  Scenario: What a digital product holds is told, not given
    Given Luisa offers a warm-up video to businesses
    Then François sees the video's title, but not its address

  Scenario: Nothing to open yet
    Given Luisa offers a digital product that holds nothing
    Then François does not see it

  Scenario: No longer on sale
    Given Luisa offers a product whose sale has ended
    Then François does not see it

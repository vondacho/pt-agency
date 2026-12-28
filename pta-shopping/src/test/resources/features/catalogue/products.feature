Feature: Products

  Scenario: A product sold out is still shown
    Given the T-shirt is on sale
    When Lucia marks it as sold out
    Then the shop still shows it, as sold out

  Scenario: Changing something else keeps it sold out
    Given the T-shirt is sold out
    When Lucia changes its price
    Then it is still sold out

  Scenario: A pass is never sold out
    When Lucia marks a pass as sold out
    Then the pass is still sold

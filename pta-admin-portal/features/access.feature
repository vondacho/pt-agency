@console
Feature: Who has the console

  Scenario: The staff of a business
    When Dana opens the console
    Then she is told that the console is not hers
    And nothing leads her to the businesses

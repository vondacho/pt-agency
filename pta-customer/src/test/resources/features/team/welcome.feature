@team
Feature: Telling someone they work for one more business

  Who is new to the platform is invited by the sign-in. Who has an account already is told by the business: nothing
  else changes for them.

  Scenario: A coach of another business
    When Fabien adds Lucia to his team as a coach
    Then she reads that she coaches for him from now on, with her usual password
    And the answer she writes goes to Fabien's business

  Scenario: The demonstration business writes to nobody
    When the demonstration business adds someone to its team
    Then nothing is sent

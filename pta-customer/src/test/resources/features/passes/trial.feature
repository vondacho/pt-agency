@passes @trial
Feature: Trying the business

  A trial is for newcomers: who has never been a client.

  Scenario: Someone new
    Given Carol has never bought anything here
    Then she may buy the trial

  Scenario: A former client
    Given Alice's only pass ended last year
    Then she may not buy the trial

  Scenario: A free pass does not take the trial away
    Given Carol has never bought anything here
    When the owner gives her a free pass for one class
    Then she may buy the trial

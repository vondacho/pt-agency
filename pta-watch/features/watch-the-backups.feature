Feature: The operator is told when the backups fail
  An extension, for a platform which has them (pta-backup): the rest of the alerts does without.

  Background:
    Given the backups are watched too

  Scenario: No backup succeeds
    When no backup has succeeded for 7 hours
    Then the operator gets an e-mail and a notification saying so, and what to do

  Scenario: They succeed again
    Given the operator was told that no backup had succeeded
    When a backup succeeds
    Then they are told that the backups succeed again

  Scenario: Their job is gone
    When the backups' job is not there for 5 minutes
    Then the operator gets an e-mail and a notification saying so, and what to do

  Scenario: The week
    When a week has passed
    Then the weekly e-mail also says how many backups were made, and when the last one was

  Scenario: Not watched
    Given the backups are not watched
    When no backup succeeds for 2 days
    Then nobody is told

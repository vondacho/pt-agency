Feature: A coach's availability
  A coach decides when clients can book appointments with them.

  Scenario: Opening hours
    Given Léa is looking at her availability
    When she adds Monday from 20:00 to 21:00, online only, and saves
    Then she reads that it is saved
    And her last opening hours are Monday from 20:00 to 21:00, online only

  Scenario: Hours that end before they start
    Given Léa is looking at her availability
    When she adds Monday from 21:00 to 20:00, online only, and saves
    Then she is told that opening hours end after they start
    And her last opening hours are Monday from 21:00 to 20:00, online only

  Scenario: Holidays
    Given Léa is looking at her availability
    When she adds a week off, then a single day without its end, and saves
    Then she reads that it is saved
    And both are there, the single day ending the day it starts

  Scenario: Appointments every 20 minutes
    When Marco looks at his availability
    Then he reads that appointments start every 20 minutes

  Scenario: A business that takes no appointments
    When Lucia opens the workspace of Lucia Núñez, who takes none
    Then the menu leads to her agenda, not to an availability

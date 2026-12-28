@passes
Feature: Free passes

  The owner can offer a client one session, without anything to pay.

  Scenario: The owner offers one session
    Given Bob is a client
    When the owner gives Bob a free pass for the Bootcamp class
    Then Bob has one free Bootcamp class, valid one month

  Scenario: One at a time for the same class
    Given Bob is a client
    And the owner gives Bob a free pass for the Bootcamp class
    When the owner gives Bob a free pass for the Bootcamp class
    Then it is refused
    And Bob has one free Bootcamp class, valid one month

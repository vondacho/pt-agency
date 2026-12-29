@team
Feature: Instructors come and go

  A coach is an instructor of each business they work for, with one account on the platform. What they do for a
  business ends when they leave it; what they did stays.

  Rule: Nobody is an instructor twice

    Scenario: Someone new
      When Nina starts coaching for Fabien
      Then sessions can be given to her

    Scenario: Asked twice
      Given Nina coaches for Fabien
      When she is added once more
      Then she is there once

    Scenario: An instructor who could not sign in yet
      Given Tom is an instructor without an account, who leads two sessions to come
      When he is given an account
      Then he still leads them, under his account

  Rule: Who leaves leads nothing more

    Scenario: The sessions to come wait for someone else
      Given Nina led yesterday's class, and leads two to come
      When she leaves
      Then her two sessions to come are still planned, with nobody to lead them
      And yesterday's class still names her
      And no session can be given to her any more

    Scenario: Her account opens nothing of the business any more
      Given Nina coaches for Fabien and for Lucia
      When she leaves
      Then she only coaches for Lucia

    Scenario: No more appointments with her
      Given Nina takes appointments
      When she leaves
      Then no appointment is offered with her

    Scenario: She comes back
      Given Nina led yesterday's class, and leads two to come
      And she left
      When she starts again
      Then she is there once
      And yesterday's class is hers

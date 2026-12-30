Feature: Training where and when it suits
  A personal training has no fixed place nor hour: the client says where, then picks a time when their coach is free.

  Scenario: Emma trains at home, online and at the gym
    One card, three places. Emma says where, then picks a time when her coach is free.

    Given Emma has bought the card of 10 personal trainings
    When she asks for a training at home, at her address in Lausanne
    Then she sees when Léa is free, day by day
    When she books next Tuesday at 10:00
    Then the times too close to it are no longer offered: Léa needs 30 minutes between two sessions
    When she books another one online on Wednesday, and one at the gym on Thursday
    Then her space shows the three trainings, each with its place
    And Léa finds them in her agenda, each with its place

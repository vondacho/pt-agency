@booking @closed-accounts
Feature: What stays of a client who left long ago

  Two years after a client closed their account, pta-customer erases who they were and tells pta-booking. The sessions they
  came to stay, for the coach's hours and the business's figures; where the client lived does not.

  Scenario: A personal training at her home
    Given Alice has had a personal training at her home, Rue du Lac 3
    When pta-booking is told that Alice is to be forgotten
    Then the session still counts, with Alice in it
    And nothing says where she lived

  Scenario: What was written about her training
    Given Alice has had a personal training at her home, Rue du Lac 3
    And the business noted "Ring at Martin" on it
    When pta-booking is told that Alice is to be forgotten
    Then nothing says where she lived, nor what was noted

  Scenario: A class is everyone's
    Given Alice has booked Monday's class with her pass
    When pta-booking is told that Alice is to be forgotten
    Then the class still says where it is

  Scenario: Someone else's training
    Given Bob has had a personal training at his home, Rue du Lac 3
    When pta-booking is told that Alice is to be forgotten
    Then the session still says where Bob lives

  Scenario: Told twice
    Given Alice has had a personal training at her home, Rue du Lac 3
    When pta-booking is told that Alice is to be forgotten
    And pta-booking is told that Alice is to be forgotten
    Then nothing says where she lived

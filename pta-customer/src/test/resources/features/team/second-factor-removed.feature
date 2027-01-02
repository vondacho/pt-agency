@second-factor
Feature: Telling someone their second factor was removed

  Who lost their phone asks the business to remove the second factor of their account. They are told each time: if they
  did not ask for it, somebody else did.

  Scenario: A coach lost their phone
    When Fabien has Lucia's second factor removed
    Then she reads that it was removed, and what to do if she did not ask for it
    And the answer she writes about it goes to Fabien's business

  Scenario: A client reads it in their language
    When Fabien has the second factor of a client who reads German removed
    Then the client reads it in German

  Scenario: The demonstration business tells nobody
    When the demonstration business has a second factor removed
    Then nobody is written to

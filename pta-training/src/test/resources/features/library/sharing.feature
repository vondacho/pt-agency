Feature: Sharing exercises with other businesses

  Scenario: Used as it is
    Given Fabien shares an exercise
    When Lucia uses it, then Fabien rewords it
    Then Lucia's library shows Fabien's new words
    And she cannot change it

  Scenario: Copied
    Given Fabien shares an exercise
    When Lucia copies it, then Fabien rewords it
    Then her copy keeps its words, is hers to change, and names Fabien as its source

  Scenario: No longer shared
    Given Lucia uses an exercise Fabien shares
    When Fabien makes it private
    Then no other business finds it, and Lucia still has it

  Scenario: Nothing else is seen
    When Lucia looks at what other businesses share
    Then she sees none of Fabien's private exercises, and none for sale

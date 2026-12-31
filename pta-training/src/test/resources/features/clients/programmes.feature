Feature: Training programmes

  Scenario: Followed once assigned
    Given Lea has drafted a programme for Camille
    Then Camille does not see it
    When Lea assigns it
    Then Camille follows it, with its exercises

  Scenario: Assigned as soon as it is written
    When Lea writes a programme for Camille and assigns it at once
    Then Camille follows it, with its exercises

  Scenario: From a template
    When Lea copies a template for Camille
    Then Camille has a draft of her own, and the template is unchanged

  Scenario: An exercise is gone
    Given Camille follows a programme
    When Lea removes one of its exercises from the library
    Then Camille still follows it, without that exercise

  Scenario: Archived although an exercise is gone
    Given one exercise of Camille's programme is gone from the library
    When Lea archives the programme
    Then it is archived

  Scenario: Only the library's exercises
    When Lea adds an exercise of Fabien's to a programme
    Then it is refused

  Scenario: Bought in the shop
    When Camille buys the template "Dance fit"
    Then she follows her own copy from today
    And hearing of the same payment twice gives her one copy only

  Scenario: Nothing left to follow
    Given every exercise of a template is gone from the library
    When Camille's payment for it arrives
    Then it is refused for good, so that the payment is refunded

  Scenario: Two years after she left
    Given Camille follows a programme
    And so does another client of Lucia's
    When pta-training is told that Camille is to be forgotten
    Then nothing written for her is left
    And the other client still follows theirs

@team
Feature: A client lost their phone

  A client may protect their account with a second factor. Should they lose the phone it is on, the owner of the
  business lets them in again.

  Scenario: Alice has a new phone
    Given Alice has an app on a phone she lost
    When Fabien resets the second factor of Alice, and says yes
    Then he reads that she was told by e-mail
    And Alice has no second factor any more

  Scenario: There is none
    When Fabien resets the second factor of Alice, and says yes
    Then he is told that there is none

  Scenario: A client who never made an account
    Given Nora never made an account
    When Fabien resets the second factor of Nora, and says yes
    Then he is told that there is none

  Scenario: A client who works for another business
    Given Nora works for another business, and has an app on a phone she lost
    When Fabien resets the second factor of Nora, and says yes
    Then he is told to ask the platform's operator, and not why
    And Nora still has her second factor

  Scenario: Dana is of the staff
    When Dana looks at Alice, one of the clients
    Then she cannot reset her second factor

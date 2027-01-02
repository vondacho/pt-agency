@console
Feature: Someone lost their phone

  The owners reset the second factor of their team and of their clients. Theirs, and that of who works for several
  businesses, is the operator's to reset.

  Scenario: An owner
    Given fabien@example.ch has an app on a phone he lost
    When Olga resets the second factor of fabien@example.ch, and says yes
    Then she was told to make sure that it is really him who asks
    And she reads that fabien@example.ch was told by e-mail
    And fabien@example.ch has no second factor any more

  Scenario: Someone who works for two businesses
    Given dana@example.ch has an app on a phone she lost
    When Olga resets the second factor of dana@example.ch, and says yes
    Then dana@example.ch has no second factor any more

  Scenario: She changes her mind
    Given fabien@example.ch has an app on a phone he lost
    When Olga resets the second factor of fabien@example.ch, then says no
    Then fabien@example.ch still has his second factor

  Scenario: There is none
    When Olga resets the second factor of fabien@example.ch, and says yes
    Then she is told that there is none

  Scenario: The e-mail does not leave
    Given fabien@example.ch has an app on a phone he lost
    And the business's e-mails do not leave
    When Olga resets the second factor of fabien@example.ch, and says yes
    Then she is asked to tell fabien@example.ch herself

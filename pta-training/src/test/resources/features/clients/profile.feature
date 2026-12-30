Feature: A client's training profile

  Scenario: Consent first
    When Camille sends her profile without her consent
    Then it is refused, and nothing is kept

  Scenario: Reviewed by a coach
    Given Camille has sent her profile
    When Lea reviews it and adds a goal
    Then it is no longer to review
    And Camille's consent and health answers are as she gave them

  Scenario: A doctor first
    When Camille answers yes to a health question
    Then Lea is told that a doctor comes first

  Scenario: A painful knee
    Given Camille says that her knee hurts
    When Lea looks at the library for her
    Then exercises that may not suit a knee are flagged, not hidden

  Scenario: Changed while the coach was reading
    Given Lea is reading Camille's profile
    When Camille adds that her knee hurts, then Lea saves her review
    Then the review is refused, and Lea is asked to read the new profile
    And the painful knee is kept

  Scenario: Sent twice at the same time
    When Camille sends her profile twice at the same time
    Then both are accepted, and one profile is to review

  Scenario: Erased with her account
    Given Camille has sent her profile
    When Camille closes her account
    Then none of its versions is left

  Scenario: Told late, once she is back
    Given Camille has closed her account, then opened it again
    And Camille has sent her profile
    When pta-training is told only now of the closing
    Then her new profile is kept

  Scenario: Erased
    When Camille erases her profile
    Then none of its versions is left

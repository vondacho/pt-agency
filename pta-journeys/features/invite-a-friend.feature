Feature: A friend comes with an invitation

  Scenario: Alice invites Paul, who reads French
    Given Fabien has chosen the sessions that may be offered, and lets his clients invite
    When Alice invites Paul, in French
    Then Paul gets an e-mail in French
    When he opens its link, creates his account and chooses the Bootcamp as his free session
    And he books next week's Bootcamp with it
    Then Alice sees that whoever she invited has registered

Feature: Who may use the workspace
  The workspace of a business is for its coaches.

  Scenario: Someone who is not a coach
    When Alice opens the workspace of Fabien Gérard
    Then she is told that her account is not a coach's, and can sign out

  Scenario: A coach of another business only
    When Lucia opens the workspace of Fabien Gérard
    Then she is told that she is a coach, but not one of Fabien Gérard, and can sign out

  Scenario: A coach who left another business
    Given Lucia Núñez took away Léa's role as a coach, though her instructor still names her
    When Léa looks at her agenda
    Then she sees "Mobility & stretching" only, and nothing of Lucia Núñez's business

  Scenario: The workspace does not answer
    Given where coaches coach cannot be read
    When Marco opens his agenda
    Then he is told that the workspace is unavailable, not that he has no access
    When it answers again, and he tries again
    Then he sees 3 sessions

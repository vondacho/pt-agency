@team
Feature: Who works here

  Fabien sees everyone, changes what they are and says who left. Dana is of the staff; Marco, Léa and Sofia coach.

  Scenario: Everyone, and who has not accepted yet
    Given Fabien added Sam Weber, sam@example.ch, as staff
    Then he sees the team:
      | who           | what                    |
      | Dana Weber    | Staff                   |
      | Fabien Gérard | Owner                   |
      | Léa Dubois    | Coach                   |
      | Marco Rossi   | Coach                   |
      | Sam Weber     | Staff, Invited          |
      | Sofia Weber   | Coach                   |

  Scenario: The invitation again
    Given Fabien added Sam Weber, sam@example.ch, as staff
    When he sends Sam Weber the invitation again
    Then he reads that it was sent again
    And Sam Weber has been invited twice

  Scenario: A coach who joins the staff
    When Fabien makes Marco Rossi of the staff too
    Then Marco Rossi is a coach and of the staff

  Scenario: Someone of the staff who coaches too
    Given Fabien added Nina Keller, nina@example.ch, as staff
    When he makes Nina Keller a coach too
    Then Nina Keller is a coach and of the staff, and has not accepted yet

  Rule: A coach leaves

    Scenario: Their sessions to come need someone else
      When Fabien removes Sofia Weber, and says yes
      Then he was told that 2 coming sessions will need another instructor, and that her work elsewhere stays
      And Sofia Weber is no longer in the team

    Scenario: He changes his mind
      When Fabien removes Sofia Weber, then says no
      Then Sofia Weber is a coach

  Rule: Someone of the staff leaves

    Scenario: They lose the back office
      Given Fabien removed Dana Weber
      When Dana opens the back office
      Then she is told that she has no access

  Rule: Only the owner decides who works here; owners are the platform's operator's to name

    Scenario: An owner
      When Fabien looks at the team
      Then he cannot remove Fabien Gérard, nor make anyone an owner

    Scenario: The staff
      When Dana looks at the instructors
      Then she can rate them, and nothing leads to the team
      And the team's page is not hers to see

    Scenario: The team cannot be read
      Given the accounts do not answer
      When Fabien opens the team
      Then he is told that the team is temporarily unavailable
      When the accounts answer again, and he tries again
      Then Marco Rossi is a coach

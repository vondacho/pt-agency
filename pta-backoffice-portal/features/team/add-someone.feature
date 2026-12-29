@team
Feature: Adding someone to the team

  Fabien owns the business. He adds who coaches for him, and who runs the back office with him. Lucia already coaches,
  in her own business.

  Rule: One name, one e-mail address, one role at least

    Scenario: A new coach
      When Fabien adds Nina Keller, nina@example.ch, as a coach
      Then he reads that Nina Keller is in the team, and was sent an e-mail
      And Nina Keller is a coach, and has not accepted yet
      And Nina Keller has been invited to choose her password
      And Nina Keller is an instructor who can be given sessions

    Scenario: A new member of the staff
      When Fabien adds Sam Weber, sam@example.ch, as staff
      Then Sam Weber is of the staff, and has not accepted yet
      And Sam Weber is not an instructor

    Scenario: Both at once
      When Fabien adds Nina Keller, nina@example.ch, as a coach and as staff
      Then Nina Keller is a coach and of the staff, and has not accepted yet

    Scenario Outline: Something is missing
      When Fabien fills in "<first name>", "<last name>" and "<address>", as a coach
      Then he is told "<refusal>"
      And what he wrote is still there: "<first name>", "<last name>" and "<address>"

      Examples:
        | first name | last name | address         | refusal                                                                  |
        | Nina       |           | nina@example.ch | Please give their first and last name, without signs such as / or @.     |
        | Nina       | Keller    | nina.example.ch | This is not a valid e-mail address.                                      |

    Scenario: No role
      When Fabien fills in "Nina", "Keller" and "nina@example.ch", as nothing
      Then he is told "Please choose at least one: coach or staff."

  Rule: Who works elsewhere already keeps what they have there, and the owner is not told

    Scenario: A coach of another business
      When Fabien adds Lu Nunez, lucia@example.ch, as a coach
      Then he reads that Lu Nunez is in the team, and was sent an e-mail
      And Lu Nunez is a coach
      And Lucia still owns and coaches in her own business, with the same password

    Scenario: Nothing tells where else they work, nor who they are there
      When Fabien adds Lu Nunez, lucia@example.ch, as a coach
      Then the page speaks of Lu Nunez, not of Lucia Núñez nor of her business

    Scenario: An address somebody registered, and never confirmed
      When Fabien adds Eve Moser, eve@example.ch, as staff
      Then he is told that Eve first has to confirm her address
      And Eve Moser is not in the team

  Rule: Nobody is there twice

    Scenario: Someone of the team already
      When Fabien adds Marco Rossi, marco@example.ch, as a coach
      Then he is told that this person is in the team already
      And Marco Rossi is there once

    Scenario: An instructor who had no access
      Given Tom Frei leads sessions, and cannot sign in
      When Fabien gives him access with tom@example.ch
      Then Tom Frei is a coach, and has not accepted yet
      And Tom Frei is still the same instructor, with his sessions and his ratings

    Scenario: It stops halfway
      Given instructors cannot be added for now
      When Fabien adds Nina Keller, nina@example.ch, as a coach
      Then he is told that it was not finished
      When instructors can be added again, and he tries again
      Then Nina Keller is a coach, and has not accepted yet
      And Nina Keller is there once

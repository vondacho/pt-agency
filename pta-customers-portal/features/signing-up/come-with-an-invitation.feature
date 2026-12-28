@signing-up @friends
Feature: Coming with an invitation

  An invitation's link, received by e-mail, gives someone new a free session. It works once, for 30 days. The business
  chooses which sessions can be offered: here the HIIT and the Bootcamp.

  Rule: Someone new chooses their free session when registering

    Scenario: A free session
      Given Mila opens the invitation Alice sent her
      Then she reads that Alice invites her, and which sessions she can choose from
      When she creates her account, and registers choosing the Bootcamp
      Then she reads in My space that her free session is ready

    Scenario: The free session could not be added
      Given invitations cannot be used for now
      And Mila opens the invitation Alice sent her
      When she creates her account, and registers choosing the Bootcamp
      Then she reads in My space that her account is ready, but not her free session
      When invitations can be used again, and she tries again
      Then she reads in My space that her free session is ready

    Scenario: Nothing left to choose
      Given Mila opens an invitation whose sessions are no longer in the catalogue
      When she creates her account
      Then she is told to ask the business for her free session
      When she gives her birth date, her gender and her address
      Then she arrives in My space

  Rule: A link that no longer works says why

    Scenario Outline: A link that is <state>
      When Lena opens an invitation that is <state>
      Then she is told "<reason>"
      And she can look at the sessions all the same

      Examples:
        | state    | reason                                                             |
        | used     | Its link was used already: it works only once.                     |
        | too old  | Its link worked for 30 days. Ask whoever invited you for a new one. |

  Rule: An invitation is for someone new

    Scenario: A client already
      When Bob opens the invitation Alice sent her friend
      Then he reads that it is for someone new, and that he can forward it

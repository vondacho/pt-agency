Feature: Inviting a client
  A coach invites people by e-mail to become clients, a few a year: their link gives a free session, once registered.

  Scenario: Inviting
    Given Marco is looking at his invitations, and may invite 4 more people this year
    When he invites pia@example.ch, in German
    Then he reads that the invitation is sent
    And it waits for an answer, and he may invite 3 more people this year
    And the invitation is in German

  Scenario Outline: Someone who is a client already
    Given Marco reads in <language>
    When he invites julien@example.ch
    Then he is told "<refusal>"

    Examples:
      | language | refusal                                    |
      | English  | This address belongs to a client already.  |
      | French   | Cette adresse est déjà celle d’un client.  |

  Scenario: None left this year
    When Léa looks at her invitations
    Then she is told that she has none left this year
    When she sends Nina's invitation again
    Then she reads that a new link left for nina@example.ch

  Scenario: Cancelling it
    Given Marco invited pia@example.ch
    When he cancels the invitation
    Then he reads that its link no longer works

  Scenario: Someone who registered
    When Marco looks at his invitations
    Then he sees that Julien Favre registered

  Scenario: Not open yet
    When Léa looks at her invitations to Lucia's
    Then she is told that the owner first chooses the sessions to offer

  Scenario: They cannot be read
    Given the invitations cannot be read
    When Marco looks at his invitations
    Then he is told that the invitations are temporarily unavailable
    When they can be read again, and he tries again
    Then he sees that Julien Favre registered

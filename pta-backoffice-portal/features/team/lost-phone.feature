@team
Feature: Someone of the team lost their phone

  Who works here signs in with their password and a second factor: a code from their phone, or a touch on their device.
  Without it they are locked out. Fabien, who owns the business and knows them, lets them in again.

  Rule: The owner resets the second factor of their team

    Scenario: A new phone
      Given Marco Rossi has an app on a phone he lost
      When Fabien resets Marco Rossi's second factor, and says yes
      Then he was told to make sure that it is really him who asks
      And he reads that Marco Rossi was told by e-mail
      And Marco Rossi has no second factor any more

    Scenario: Too many wrong codes
      Given Marco Rossi is locked out, after ten wrong codes
      When Fabien resets Marco Rossi's second factor, and says yes
      Then Marco Rossi can sign in again

    Scenario: He changes his mind
      Given Marco Rossi has an app on a phone he lost
      When Fabien resets Marco Rossi's second factor, then says no
      Then Marco Rossi still has his second factor

    Scenario: There is none
      When Fabien resets Marco Rossi's second factor, and says yes
      Then he is told that there is none

    Scenario: The e-mail does not leave
      Given Marco Rossi has an app on a phone he lost
      And no e-mail leaves for now
      When Fabien resets Marco Rossi's second factor, and says yes
      Then he is asked to tell Marco Rossi himself
      And Marco Rossi has no second factor any more

  Rule: One business never opens the door of another

    Scenario: Someone who works elsewhere too
      Given Léa Dubois has an app on a phone she lost
      When Fabien resets Léa Dubois's second factor, and says yes
      Then he is told to ask the platform's operator, and not why
      And Léa Dubois still has her second factor

    Scenario: An owner
      When Fabien looks at the team
      Then he cannot reset the second factor of Fabien Gérard

Feature: A second factor at sign-in

  A password may be stolen or guessed. With a second factor, whoever has the password still needs the person's phone,
  computer or security key. A client decides for themselves, and can come back on it.

  Scenario: Carol protects her account
    Given Carol signs in on Fabien Gérard's site with her password alone
    When she adds an authenticator app to her account
    Then her next sign-in asks for a code of her app, and a wrong one does not let her in
    And she gets in with the right one
    When she removes the app from her account
    Then her password is enough again

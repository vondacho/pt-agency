Feature: A second factor at sign-in

  A password may be stolen or guessed. With a second factor, whoever has the password still needs the person's phone,
  computer or security key. A client decides for themselves, and can come back on it; who works for a business must
  have one.

  Scenario: Carol protects her account
    Given Carol signs in on Fabien Gérard's site with her password alone
    When she adds an authenticator app to her account
    Then her next sign-in asks for a code of her app, and a wrong one does not let her in
    And she gets in with the right one
    When she removes the app from her account
    Then her password is enough again

  Scenario: Who works there has no choice, and may lose their phone
    Given Lucia signs in on her own site with her password alone
    When she opens her back office
    Then she has to set up a second factor: there is no way around it
    When she adds the app of her phone
    Then she is in her back office
    When Lucia loses her phone, and Olga resets her second factor
    Then Lucia reads in an e-mail that it was removed
    And at her next sign-in she sets up a new one

  Scenario: The platform's only operator loses their phone
    Given Olga signs in to the console, with a code of her phone's app
    When she loses her phone, and nobody else can let her in
    Then she is let in again from the server
    And at her next sign-in to the console she sets up a new one

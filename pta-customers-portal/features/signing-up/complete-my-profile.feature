@signing-up
Feature: Completing my profile

  Creating an account and confirming its e-mail happen at the identity provider. The business then needs a few details:
  with them, whoever signed up is a client. Mila is new; Nora is a client who only ever came to the desk.

  Rule: A few details make a new client

    Scenario: A new client
      Given Mila has just created an account
      When she gives her birth date, her gender and her address
      Then she arrives in My space

    Scenario: Something is missing
      Given Mila has just created an account
      When she gives her gender and her address, not her birth date
      Then she is asked for her birth date, and is no client yet

    Scenario: An e-mail not confirmed yet
      Given Theo reads the site in French
      And Theo has just created an account, without confirming his e-mail
      When he gives his birth date, his gender and his address
      Then he is told in French to confirm his e-mail first

  Rule: Who the business knows by their e-mail is not registered twice

    Scenario: Already known at the desk
      Given Nora has just created an account
      When she gives her birth date, her gender and her address
      Then she finds her Unlimited pass in My space

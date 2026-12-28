@rewards
Feature: Thanking clients who bring new ones

  What a client gets for a new client is the owner's to decide.

  Rule: A friend invited brings a free class, once they come

    Background:
      Given an invitation gives one Bootcamp class
      And clients may invite
      And the owner rewards invitations
      And Alice invited Carol
      And Carol registers with the link and chooses the Bootcamp class

    Scenario: The friend takes their first class
      When Carol's booking with her free pass is confirmed
      Then Alice may choose one free class

    Scenario: The friend has only registered
      Then Alice has earned nothing

    Scenario: The reward stays
      Given Carol's booking with her free pass is confirmed
      When Carol cancels her booking
      Then Alice may choose one free class

  Rule: A gift brings more of what was offered, when it brings a new client

    Background:
      Given the owner gives 1 month for each yearly subscription offered
      And Alice has a yearly subscription
      And Alice offers Carol a yearly subscription
      And Alice's payment is received

    Scenario: A gift brings a new client
      When Carol uses it
      Then Alice's own subscription lasts 1 month longer

    Scenario: The gift goes to someone who is already a client
      Given Carol has been a client since last year
      When Carol uses it
      Then Alice has earned nothing

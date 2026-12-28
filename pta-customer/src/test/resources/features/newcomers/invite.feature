@invitations
Feature: Inviting someone new

  A link sent by e-mail lets one person register as a new client, and gives them one free class.

  Background:
    Given an invitation gives one Bootcamp class
    And clients may invite

  Rule: One link, one new client, one free class

    Scenario: A friend registers with the link
      Given Alice invited Carol
      When Carol registers with the link and chooses the Bootcamp class
      Then Carol has one free Bootcamp class, valid one month

    Scenario: The link was already used
      Given Alice invited Carol
      And Carol registers with the link and chooses the Bootcamp class
      When someone else registers with the same link
      Then they get no free pass

    Scenario: The link is too old
      Given Alice invited Carol 31 days ago
      When Carol registers with the link and chooses the Bootcamp class
      Then they get no free pass

    Scenario: The catalogue does not answer when Carol registers
      Given Alice invited Carol
      And the catalogue does not answer in time
      And Carol registers with the link and chooses the Bootcamp class
      When she tries again once it answers
      Then Carol has one free Bootcamp class, valid one month

  Rule: The owner decides who invites, and how many

    Scenario: Clients may not invite
      Given the owner does not let clients invite
      When Alice invites Carol
      Then it is refused
      And Carol receives nothing

    Scenario Outline: Everyone but the owner has a yearly limit
      Given the limit is 5 people a year
      And <who> has invited 5 people this year
      When <who> invites one more
      Then it is <answer>

      Examples:
        | who       | answer  |
        | a client  | refused |
        | a coach   | refused |
        | the staff | refused |
        | the owner | sent    |

  Rule: Nobody is bothered twice, nor learns who is a client

    Scenario: A client invites someone who is a client already
      Given Bob is a client
      When Alice invites Bob
      Then she is told this address can't be invited, and not why

    Scenario: Someone else has invited them
      Given Bob invited Carol
      When Alice invites Carol
      Then she is told this address can't be invited, and not why

    Scenario: The former invitation was cancelled
      Given the owner invited Carol, then cancelled the invitation
      When Alice invites Carol
      Then it is sent

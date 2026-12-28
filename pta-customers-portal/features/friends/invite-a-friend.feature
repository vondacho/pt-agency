@friends
Feature: Inviting a friend

  When the business allows it, a client invites friends by e-mail, five a year here. Whoever is invited gets a free
  session. Alice has all her invitations left, Bob sent his five.

  Rule: A client invites from My space, up to so many a year

    Scenario: Inviting
      When Alice invites pia@example.ch
      Then she reads that the invitation is sent
      And she sees it waiting

    Scenario: None left this year
      When Bob looks at My space
      Then he reads that he has no invitation left, and cannot send any

  Rule: Nobody learns from here who is a client

    Scenario: An address that cannot be invited
      When Alice invites nora@example.ch
      Then she reads only that this address can't be invited

  Rule: An invitation not used yet can be cancelled

    Scenario: Cancelling
      Given Alice invites pia@example.ch
      And she sees it waiting
      When she cancels it
      Then she sees it cancelled

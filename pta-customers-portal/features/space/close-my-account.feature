@closing
Feature: Closing my account

  A client leaves the business: they read what they lose, then close their account themselves. It is their account in this
  business: what they are elsewhere on the platform does not change.

  Rule: I know what I lose before closing

    Scenario: Alice has two sessions booked, and a pass
      When Alice wants to close her account
      Then she reads which session is given back, and which is not
      And she reads that her Unlimited pass cannot be used any more
      And she reads that her training profile is erased, and until when her name is kept
      And she can still keep her account

    Scenario: What she loses cannot be read
      Given what closing an account changes cannot be read
      When Alice wants to close her account
      Then she cannot close it for now

  Rule: Once closed, I open it again when I come back

    Scenario: Alice closes her account
      When Alice closes her account
      Then she reads that it is closed, in place of My space
      And she is offered to open it again, where she would buy a pass

    Scenario: She comes back
      Given Alice closed her account
      When she opens it again
      Then she finds My space again

    Scenario: The business closed it
      Given the business closed Emma's account
      When Emma opens the site
      Then she reads that only the business can open it again

  Rule: Two years later I am forgotten, and welcome as anyone new

    Scenario: Emil comes back after three years
      Given Emil closed his account three years ago
      When Emil signs in
      Then he is welcomed as someone new, and nothing says that he had an account
      When he completes his profile
      Then he arrives in My space

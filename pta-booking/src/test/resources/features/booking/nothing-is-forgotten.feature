@booking @passes
Feature: What a booking costs or gives back is never forgotten

  The other services take a session from a pass, or give it back, once they are told. pta-booking can stop at any moment:
  a new version is deployed, a machine fails. What it has saved is told all the same.

  Rule: What is saved is told, even after an interruption

    Scenario: Interrupted just after a cancellation
      Given Alice has booked Monday's class with her pass
      And the service stops as soon as it has cancelled a session
      When the business cancels Monday's class
      And the service is back
      Then Alice gets her session back on her pass, once

    Scenario: Interrupted just after a booking
      Given Alice holds a pass
      And the service stops as soon as it has booked a session
      When Alice books Monday's class
      And the service is back
      Then the class is taken from her pass, once

  Rule: What is not saved is not told

    Scenario: The class was changed meanwhile
      Given Monday's class is being changed by someone else
      When Alice books it at that moment and is refused
      Then nothing is taken from her pass

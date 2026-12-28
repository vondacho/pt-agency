@planning @passes @payment
Feature: Cancelling a session the business had planned

  A business sometimes cancels what it had planned: a coach is ill, a room is closed. Whoever paid for a place gets it
  back, whatever paid for it.

  Rule: Clients get back what they paid

    Scenario: A session paid with a pass is given back
      Given Alice has booked Monday's class with her pass
      When the business cancels Monday's class
      Then Alice gets her session back on her pass

    Scenario: An online payment is refunded
      Given Bob has paid online for his personal training
      When the business cancels his personal training
      Then Bob's payment is refunded

    Scenario: The clients' own cancellation deadline does not apply
      Given Alice has booked a class starting in a few minutes with her pass
      And Alice can no longer cancel it herself
      When the business cancels it
      Then Alice gets her session back on her pass

  Rule: Who took part gets nothing back

    Scenario: The class was partly given
      Given Alice and Nora have booked today's class with their passes
      And Alice was marked as having come, and Nora was not
      When the business cancels today's class
      Then only Nora gets her session back

  Rule: What the client paid with does not have to answer at once

    Scenario: The clients' service is slow
      Given Alice has booked Monday's class with her pass
      And the clients' service does not answer in time
      When the business cancels Monday's class
      Then the class is no longer planned
      And Alice gets her session back on her pass

  Rule: A cancelled session has no more seats to give

    Scenario: Nobody moves up from the waiting list
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When the business cancels Monday's class
      Then Nora is neither booked nor charged

  Rule: The later sessions of a series can go with it

    Scenario: Cancelling the rest of a series
      Given Alice has booked the next three classes of a weekly series
      When the business cancels the second one and those after
      Then Alice gets two sessions back
      And she is still booked in the first one

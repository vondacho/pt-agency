@passes
Feature: Passes and what they pay for

  A pass holds a number of sessions, to use before a day. Each session booked with it costs one, and comes back when the
  booking is cancelled.

  Rule: A pass pays for its sessions, once each

    Scenario: A booked session is taken from the pass
      Given Alice has a pass with 10 sessions
      When her booking for Monday's class is confirmed
      Then she has 9 sessions left

    Scenario: The same booking is announced twice
      Given Alice has a pass with 10 sessions
      When her booking for Monday's class is confirmed
      And the same booking is announced again
      Then she has 9 sessions left

    Scenario: A cancelled session is given back
      Given Alice has a pass with 10 sessions
      And her booking for Monday's class is confirmed
      When she cancels it
      Then she has 10 sessions left

    Scenario: The cancellation is heard before the booking
      Given Alice has a pass with 10 sessions
      When the cancellation of her booking arrives before the booking itself
      Then she has 10 sessions left

    Scenario: She books the same class again
      Given Alice has a pass with 10 sessions
      And the cancellation of her booking arrives before the booking itself
      When she books the same class again
      Then she has 9 sessions left

  Rule: One pass of a kind at a time, unless it is used up

    Scenario: She still has sessions
      Given Alice has 3 sessions left on her pass
      When she wants to buy the same pass, starting today
      Then she is told until when she holds hers
      And it can't be bought

    Scenario: She has used them all
      Given Alice has no session left on her pass, valid until next year
      When she buys the same pass again
      Then she has 10 sessions to use from today

    Scenario: A session of the former pass comes back
      Given Alice has no session left on her pass, valid until next year
      And she buys the same pass again
      When she cancels a session paid with the former one
      Then she has 1 session left on the former one, until its own last day
      And she has 10 sessions to use from today

  Rule: A session the business cancels can be used later

    Scenario: The pass is about to end
      Given Alice has booked a class with a pass that ends in 2 days
      When the business cancels the class
      Then she has her session back, to use within 14 days

    Scenario: The pass has ended since
      Given Alice has booked a class with a pass that ended yesterday
      When the business cancels the class
      Then she has her session back, to use within 14 days

    Scenario: The pass is valid for long
      Given Alice has booked a class with a pass that ends in 60 days
      When the business cancels the class
      Then she has her session back, to use within 60 days

    Scenario: She cancels herself
      Given Alice has booked a class with a pass that ends in 2 days
      When she cancels it
      Then she has her session back, to use within 2 days

    Scenario: She holds the next pass already
      Given Alice has booked a class with a pass that ends in 2 days
      And she has bought the next one, from the day after
      When the business cancels the class
      Then she has her session back, to use within 14 days
      And she still has the next one

  Rule: What was paid for is never lost

    Scenario: The payment is announced twice
      When Bob's payment for a pass is announced twice
      Then he has one pass

    Scenario: Several purchases at the same moment
      When Bob's payments for three different passes arrive together
      Then he has all three passes

    Scenario: A purchase while sessions are being counted
      Given Alice has a pass with 10 sessions
      When she buys a subscription while 6 bookings are taken from her pass
      Then she has the subscription
      And she has 4 sessions left

    Scenario: The clients' records are out of order for hours
      Given Alice cancelled a class booked with her pass
      And her pass could not be read for three hours
      When it can be read again
      Then the session is back on her pass

  Rule: A gift of the same pass follows what is left to use

    Scenario: The pass already held is used up
      Given Bob has no session left on his pass, valid until next year
      When he uses a gift of the same pass
      Then he has 10 sessions to use from today

    Scenario: The pass already held still has sessions
      Given Bob has 3 sessions left on his pass
      When he uses a gift of the same pass
      Then the gift starts the day after his pass ends

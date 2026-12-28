@planning @passes @payment
Feature: Cancelling a session from the back office

  Dana, of the staff, cancels what cannot take place. Clients get back what they paid by themselves; telling them is
  still Dana's to do.

  Rule: Before anything is cancelled, Dana knows what it does to the clients

    Scenario: Cancelling a class
      Given Dana is looking at tonight's Bootcamp, which Alice and Nora have booked
      When she cancels it
      Then she was told that the 2 bookings are given back, and that she must tell the clients herself
      And tonight's Bootcamp is no longer in the planning

    Scenario: Cancelling the rest of a series
      Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
      When she cancels it with the later ones
      Then she was told that the 2 bookings are given back, and that she must tell the clients herself
      And the Small group HIIT is still in this week's planning
      And it is no longer in the planning of the two weeks after

  Rule: Nothing is cancelled until Dana says so

    Scenario: She changes her mind
      Given Dana is looking at tonight's Mobility & stretching, which Nora has booked
      When she starts cancelling it, then changes her mind
      Then tonight's Mobility & stretching is still in the planning

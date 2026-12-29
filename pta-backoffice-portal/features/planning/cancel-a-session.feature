@planning @passes @payment
Feature: Cancelling a session from the back office

  Dana, of the staff, cancels what cannot take place. Clients get back what they paid by themselves, and are told
  by e-mail, with a word from Dana if she likes.

  Rule: Before anything is cancelled, Dana knows what it does to the clients

    Scenario: Cancelling a class
      Given Dana is looking at tonight's Bootcamp, which Alice and Nora have booked
      When she cancels it
      Then she was told that the 2 bookings are given back
      And tonight's Bootcamp is no longer in the planning

    Scenario: Cancelling the rest of a series
      Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
      When she cancels it with the later ones, with the word "Marco is ill, sorry!"
      Then she was told that the 2 bookings are given back, and that the clients are told by e-mail
      And the Small group HIIT is still in this week's planning
      And it is no longer in the planning of the two weeks after

  Rule: Nothing is cancelled until Dana says so

    Scenario: She changes her mind
      Given Dana is looking at tonight's Mobility & stretching, which Nora has booked
      When she starts cancelling it, then changes her mind
      Then tonight's Mobility & stretching is still in the planning

    Scenario: A word with a link
      Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
      When she cancels it with the later ones, with the word "All on www.example.com"
      Then she reads that the word holds a link
      And the Small group HIIT is still in this week's planning

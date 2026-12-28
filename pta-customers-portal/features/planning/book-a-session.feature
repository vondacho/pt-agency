@planning @passes
Feature: Booking a session on the site

  Clients book their place by themselves, on a computer or a phone, with the pass they hold. Alice has an unlimited
  subscription, Bob has no pass, Hugo was offered a free Bootcamp, Julien trains in a few hours. Lena only visits.

  Rule: Anyone sees what is planned; booking is for who signed in

    Scenario: A visitor looks around
      When Lena looks at next week's sessions
      Then she sees the Small group HIIT, and is invited to sign in to book it

  Rule: Who holds a pass for the session books it, and may change their mind in time

    Scenario: With a subscription
      Given Alice is looking at next week's Bootcamp
      When she books it
      Then she reads "You're booked"
      And she finds it in My space

    Scenario: Changing her mind
      Given Alice is looking at next week's Small group HIIT, which she has booked
      When she cancels her booking
      Then it is no longer in My space

    Scenario: A free session
      Given Hugo is looking at next week's Bootcamp
      Then he sees that his free session pays for it
      When he books it
      Then he reads "You're booked"

    Scenario: Too late to cancel
      When Julien looks at the Small group HIIT he has in a few hours
      Then he sees that cancellation is closed, and no way to cancel

    Scenario: Too late to cancel, from My space, in French
      Given Julien reads the site in French
      When he cancels in My space the Small group HIIT he has in a few hours
      Then he is told in French that cancellations close 12 hours before

  Rule: A full session has a waiting list

    Scenario: A full session
      Given Alice is looking at next week's Mobility & stretching, which is full
      When she joins the waiting list
      Then she reads "On the waiting list"

  Rule: Without a pass, clients are told what they need, in their language

    Scenario: Without a pass
      Given Bob is looking at next week's Bootcamp
      When he books it
      Then he is told that he needs a pass, and led to the shop

    Scenario: Without a pass, in French
      Given Bob reads the site in French
      And he is looking at next week's Bootcamp
      When he books it
      Then he is told so in French, and led to the shop

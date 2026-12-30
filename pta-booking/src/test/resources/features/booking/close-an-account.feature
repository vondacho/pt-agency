@booking @closed-accounts
Feature: A client closes their account

  pta-customer closes it, then tells pta-booking: the client's bookings to come are cancelled. What pays for them is given
  back as when the client cancels them one by one: until the course's deadline, not after it.

  Rule: The seats are free again

    Scenario: In time
      Given Alice has booked Monday's class with her pass
      When Alice closes her account
      Then she is no longer booked in it
      And her pass gets the session back
      And she is not told of each session: the message of the closing says it

    Scenario: The seat goes to who was waiting
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When Alice closes her account
      Then Nora is told that she has a seat

    Scenario: Too late to cancel
      Given Alice has booked a class starting in a few minutes with her pass
      And Alice can no longer cancel it herself
      When Alice closes her account
      Then she is no longer booked in it
      And her pass does not get the session back

    Scenario: A personal training paid online
      Given Bob has paid online for his personal training
      When Bob closes his account
      Then Bob's payment is refunded
      And its slot is free again

    Scenario: A slot kept while he pays
      Given a slot is kept for Bob while he pays
      When Bob closes his account
      Then its slot is free again

    Scenario: What is over stays
      Given Alice and Nora have booked today's class with their passes
      When Alice closes her account
      Then she is still booked in it

  Rule: Told twice, or late, it changes nothing more

    Scenario: Told twice
      Given Alice has booked Monday's class with her pass
      When Alice closes her account
      And pta-booking is told again
      Then her pass gets the session back

    Scenario: Told late, once she is back
      Given Alice closed her account yesterday and opened it again
      And Alice has booked Monday's class with her pass
      When pta-booking is told only now of yesterday's closing
      Then she is still booked in it

  Rule: The client reads beforehand what is cancelled

    Scenario: One in time, one too late
      Given Alice has booked Monday's class with her pass
      And she has booked another one starting in a few minutes
      When she asks what closing her account cancels
      Then she reads both classes, the later one alone giving its session back

  Rule: A closed account books nothing

    Scenario: A class
      Given Emma has closed her account
      When Emma books Monday's class
      Then the booking is refused: her account is closed
      And nobody is booked in the class

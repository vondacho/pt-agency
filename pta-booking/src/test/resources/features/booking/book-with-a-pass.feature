@booking @passes
Feature: Booking a session with a pass

  Rule: The client needs a pass that opens the session

    Scenario: The pass pays for the session
      When Alice books Monday's class
      Then Alice is booked in it
      And the session is taken from her pass

    Scenario: Without a pass
      When Bob books Monday's class
      Then the booking is refused: he has no pass for it

  Rule: No booking without knowing what the client holds

    Scenario: The clients' service does not answer in time
      Given the clients' service does not answer in time
      When Alice books Monday's class
      Then the booking is refused for now
      And nobody is booked in the class

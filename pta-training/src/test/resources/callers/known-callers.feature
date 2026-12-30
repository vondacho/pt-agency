Feature: Only the platform's own parts are answered

  Rule: A client's health answers are for the client and their coaches

    Scenario: The client reads their own
      When the customers' portal asks for Alice's health answers
      Then it is answered

    Scenario: Someone who does not say who they are
      When a call for Alice's health answers comes without a caller's key
      Then it is refused, and nothing of them is told

    Scenario: The back office does not need them
      When the back office asks for Alice's health answers
      Then it is refused, and nothing of them is told

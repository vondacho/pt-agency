Feature: Only the platform's own parts are answered

  Rule: A service knows who calls it

    Scenario: A portal reads a business
      When the customers' portal asks for Studio Nord
      Then it gets Studio Nord

    Scenario: Someone who does not say who they are
      When a call comes without a caller's key
      Then it is refused, and nothing of the business is told

    Scenario: Someone who pretends to be a portal
      When a call says it is the back office, with another caller's key
      Then it is refused, and nothing of the business is told

  Rule: Each caller does what it needs, no more

    Scenario: The customers' portal does not change a business
      When the customers' portal changes Studio Nord
      Then it is refused, and Studio Nord stays as it was

    Scenario: The console registers a business
      When the console registers Studio Sud
      Then Studio Sud is registered

  Rule: What must stay open stays open

    Scenario: Is it alive?
      When the cluster asks for the service's health
      Then it answers, without a key

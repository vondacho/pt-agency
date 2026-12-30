Feature: Only the platform's own parts are answered, and Stripe

  Rule: Stripe has no key of the platform: it signs what it sends

    Scenario: A notification from Stripe
      When Stripe tells of something, with its signature
      Then it is heard, without a caller's key

    Scenario: A notification that is not from Stripe
      When somebody else tells of something, as if they were Stripe
      Then it is not believed

  Rule: The fees of every business are for whoever runs the platform

    Scenario: The console reads them
      When the console asks for the fees of every business
      Then it gets them

    Scenario: The back office of one business does not
      When the back office asks for the fees of every business
      Then it is refused

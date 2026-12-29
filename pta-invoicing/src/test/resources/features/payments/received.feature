Feature: What was paid to a business

  Rule: A business lists what was paid to it online, the latest payment first

    Scenario: Paid, and refunded since
      Given Bob paid for a personal training
      And he paid for a pass after it
      And the training was cancelled in time
      When the business looks at its payments
      Then it finds the pass first, then the training, refunded

    Scenario: What was left without paying is not one
      Given Alice went to pay for a pass
      And she leaves without paying
      When the business looks at its payments
      Then her order is not among them

    Scenario: Another business's payments are not its own
      Given Bob paid for a personal training
      When another business looks at its payments
      Then it does not find Bob's

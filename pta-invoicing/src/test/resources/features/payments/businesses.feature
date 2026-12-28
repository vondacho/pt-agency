Feature: Businesses paid on their own account

  Rule: The money goes to the business

    Scenario: A client pays
      Given Lucia's account takes payments, and the platform's fee is 5%
      When a client pays her 170 francs
      Then the payment is made to Lucia's account
      And 8.50 francs go to the platform

    Scenario: A refund gives the fee back too
      Given a client paid Lucia 170 francs
      When this payment is refunded
      Then the client gets 170 francs back
      And the platform gives its 8.50 francs back

    Scenario: Her account is not ready
      Given Lucia has not finished setting up her account
      Then her shop does not offer to pay online
      When Stripe tells that her account is ready
      Then her shop offers to pay online

  Rule: Businesses buy from each other

    Scenario: A product
      Given Lucia offers her bottle to businesses at 16 francs
      When Fabien's business pays for one
      Then 16 francs are charged
      And the bottle waits for his business at Lucia's studio

    Scenario: A pack of exercises
      Given Lucia sells a pack of exercises
      When Fabien's business pays for it
      Then his coaches can use it

    Scenario: A pack with nothing left in it
      Given every exercise of a pack Lucia sells is gone
      When Fabien's business pays for it
      Then its payment is refunded

    Scenario: A pack it has already
      Given Fabien's business has Lucia's pack
      When it wants to buy it again
      Then it is refused, before paying

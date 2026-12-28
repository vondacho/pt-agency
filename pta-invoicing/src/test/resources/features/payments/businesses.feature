Feature: Businesses paid on their own account

  Rule: The money goes to the business

    Scenario: A client pays
      Given Luisa's account takes payments, and the platform's fee is 5%
      When a client pays her 170 francs
      Then the payment is made to Luisa's account
      And 8.50 francs go to the platform

    Scenario: A refund gives the fee back too
      Given a client paid Luisa 170 francs
      When this payment is refunded
      Then the client gets 170 francs back
      And the platform gives its 8.50 francs back

    Scenario: Her account is not ready
      Given Luisa has not finished setting up her account
      Then her shop does not offer to pay online
      When Stripe tells that her account is ready
      Then her shop offers to pay online

  Rule: Businesses buy from each other

    Scenario: A product
      Given Luisa offers her bottle to businesses at 16 francs
      When François' business pays for one
      Then 16 francs are charged
      And the bottle waits for his business at Luisa's studio

    Scenario: A pack of exercises
      Given Luisa sells a pack of exercises
      When François' business pays for it
      Then his coaches can use it

    Scenario: A pack it has already
      Given François' business has Luisa's pack
      When it wants to buy it again
      Then it is refused, before paying

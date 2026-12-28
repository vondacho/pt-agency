Feature: Paying online

  Rule: What is paid for is given, once

    Scenario: A pass is paid
      Given Alice went to pay for a pass
      When her payment is received
      Then she has her pass

    Scenario: The payment is announced twice
      Given Alice went to pay for a pass
      When her payment is announced twice
      Then she has one pass

    Scenario: She comes back before the payment is announced
      Given Alice went to pay for a pass
      When she comes back to the shop, having paid
      Then she has her pass

    Scenario: She gives up
      Given Alice went to pay for a pass
      When she leaves without paying
      Then she has no pass, and nothing was charged

    Scenario: The payment comes days later
      Given Alice chose to pay by bank reference
      Then her order waits for the payment
      When the payment is received 3 days later
      Then she has her pass

  Rule: A paid order is never given up

    Scenario: The clients' service is down for a moment
      Given the clients' service does not answer
      When Alice's payment is received
      Then her order is paid, and her pass is on its way
      When the clients' service answers again
      Then she has her pass

    Scenario: The clients' service is down for hours
      Given Alice's pass could not be given 10 times in a row
      When the clients' service answers again
      Then she has her pass

  Rule: What cannot be given is refunded

    Scenario: The same pass was paid twice
      Given Alice went to pay for the same pass in two tabs
      When both payments are received
      Then she has one pass
      And the second payment is refunded

    Scenario: The same digital product was paid twice
      Given Alice went to pay for the same video course in two tabs
      When both payments are received
      Then she can open it
      And the second payment is refunded

    Scenario: The refund does not go through at first
      Given the slot Bob is paying for was taken by someone else
      And Stripe does not answer when he is to be refunded
      When Stripe answers again
      Then his payment is refunded, once

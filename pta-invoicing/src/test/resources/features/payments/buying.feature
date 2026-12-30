Feature: What can be bought

  Rule: The catalogue's price is charged

    Scenario: In the business's currency
      Given the group card costs 220 francs
      When Alice goes to pay for it
      Then Stripe asks her for 220 francs

  Rule: What cannot be given is refused before paying

    Scenario: A pass still held
      Given Alice holds the unlimited pass
      When she wants to buy it again
      Then it is refused, as she holds it already
      And nothing is asked of Stripe

    Scenario: A trial, to a former client
      Given Bob has been a client before
      When he wants to buy the trial week
      Then it is refused, as it is for newcomers

    Scenario: A product sold out
      Given the T-shirt is sold out
      When Alice wants to buy it
      Then it is refused, as it is sold out

    Scenario: A digital product already bought
      Given Alice bought the video course
      When she wants to buy it again
      Then it is refused, as it is hers already

    Scenario Outline: A closed account
      Given Emma's account is closed
      When she goes to pay for <what>
      Then it is refused, as her account is closed

      Examples:
        | what                  |
        | the group card        |
        | the video course      |
        | a personal training   |

  Rule: A demo business takes no payment

    Scenario: A visitor tries its shop
      Given a demo business
      Then its shop does not offer to pay online
      And a payment is refused

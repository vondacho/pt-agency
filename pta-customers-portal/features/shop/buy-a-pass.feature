@shop @passes @payment
Feature: Getting a pass in the shop

  Clients buy a subscription or a card online, from the day they choose, or ask for it and pay at the desk. Bob has never
  been a client, Alice has an unlimited subscription, Carla's 10-session card is used up.

  Rule: The trial is for newcomers

    Scenario: A newcomer
      When Bob looks at the shop
      Then the first thing he sees is the Trial week

    Scenario: A client already
      When Alice looks at the shop
      Then she is not offered the Trial week

  Rule: A pass paid online is theirs from the day they chose

    Scenario: Paying online
      When Bob buys the 10-session group card from next week, and pays
      Then he is thanked, and reads that it starts next week

    Scenario: Leaving without paying
      When Bob buys the 10-session group card from next week, and leaves without paying
      Then he is told that nothing was charged

    Scenario: Paid, but it could not be given
      When Bob buys the Monthly group pass from next week, and pays
      Then he is told that his payment is refunded

  Rule: One pass of a kind at a time, unless it is used up

    Scenario: Already held
      When Alice looks at the shop
      Then she reads until when she has the Unlimited pass, and cannot buy it

    Scenario: Used up
      When Carla looks at the shop
      Then she can buy the 10-session group card again

  Rule: A pass asked for waits for the business to confirm it

    Scenario: Asking at the desk
      When Bob asks for the Monthly group pass
      Then he sees it waiting in My space
      When he cancels his request
      Then it is no longer waiting in My space

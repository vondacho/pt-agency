Feature: From a first visit to the class

  Someone new does everything on the business's site, and the business finds it at once: the coach on their agenda, the
  owner in the back office.

  Scenario: Nina's first class
    Given Nina has created her account on Fabien Gérard's site, with the code she got by e-mail
    When she buys the 10-session group card, and pays
    And she books next week's Bootcamp with it
    Then Marco, who leads it, finds Nina among those who come
    And Fabien finds Nina among his clients, with the card she paid
    And he finds her payment in his payments

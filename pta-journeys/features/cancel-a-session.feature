Feature: A session is cancelled, and gives back what it cost

  Dana cancels a session in the back office. What each client paid comes back by itself: a session on their card, or the
  money.

  Scenario: Paid with a card
    Given Lena has booked a class with her 10-session card, and Alice too: it takes place
    When Dana cancels the class
    Then Lena has 10 sessions on her card again, and the class has left her space

  Scenario: Paid online
    Given Jonas has paid online for a personal training with Léa
    When Dana cancels the training
    Then Jonas reads that his payment is refunded
    And Fabien finds the refund in his payments

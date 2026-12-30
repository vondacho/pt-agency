Feature: A session is cancelled, and gives back what it cost

  Dana cancels a session in the back office. What each client paid comes back by itself: a session on their card, or the
  money. And each client is told by e-mail, in their language.

  Scenario: A class is cancelled, paid with a card
    The coach is ill. The front desk cancels the class once: each client has their session back, and is told why.

    Given Lena has booked a class with her 10-session card, and Alice too: it takes place
    When Dana cancels the class, with the word "Marco is ill, sorry!"
    Then Lena has 10 sessions on her card again, and the class has left her space
    And she is told by e-mail, in English as she reads the site, that her session is back, with Dana's word

  Scenario: A training is cancelled, paid online
    What was paid online is refunded by itself: the client reads it on their page, the owner in the payments.

    Given Jonas has paid online for a personal training with Léa
    When Dana cancels the training
    Then Jonas reads that his payment is refunded
    And Fabien finds the refund in his payments

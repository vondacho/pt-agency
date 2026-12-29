Feature: Offering a gift
  A coach offers a pass or a subscription by e-mail, and pays it: the link leaves once it is paid. A gift of Marco's is
  on its way already.

  Scenario: Offering and paying it
    When Marco offers the 10-session group card, for CHF 220, to elena@example.ch
    And he pays it
    Then he reads that it is paid, and his gift is sent

  Scenario: Leaving without paying
    When Marco offers the 10-session group card, for CHF 220, to elena@example.ch
    And he comes back without paying it
    Then he reads that nothing was charged, and his gift waits to be paid
    When he cancels it
    Then he reads that the gift to elena@example.ch is cancelled

  Scenario: A message with a link
    When Marco offers a card with the message "Look at www.example.com"
    Then he is told that a message has no link, and what he wrote is still there

  Scenario: Sent to the wrong address
    When Marco sends his gift again, to elena.rossi@example.ch
    Then he reads that a new link left for elena.rossi@example.ch

  Scenario: A business without online payments
    When Léa looks at the gifts at Lucia's
    Then she is told that only the owner can offer there

  Scenario: The payments do not answer
    Given the payments do not answer
    When Marco looks at his gifts
    Then he is told that payment is temporarily unavailable, not that there is none
    When they answer again, and he tries again
    Then he can offer a card

  Scenario: The shop does not answer
    Given the shop does not answer
    When Marco looks at his gifts
    Then he still sees the gift he offered, and is told that nothing can be offered for now
    When it answers again, and he tries again
    Then he can offer a card

@friends @payment
Feature: Offering a pass

  A client offers a pass or a subscription to someone, by e-mail: it is paid first, then the link leaves. Whoever opens
  it has the pass from the day they accept it. Julien's gift is on its way already.

  Rule: The link leaves once the gift is paid

    Scenario: Paying for it
      When Alice offers the 10-session group card to elena@example.ch, with the message "Happy birthday!"
      And she pays
      Then she reads that her gift is on its way

    Scenario: Leaving without paying
      When Alice offers the 10-session group card to elena@example.ch, with the message "Happy birthday!"
      And she comes back without paying
      Then her gift waits in My space, to be paid
      When she cancels her gift
      Then she reads that it is cancelled

  Rule: A message goes with it, without any link

    Scenario: A message with a link
      When Alice offers the 10-session group card to elena@example.ch, with the message "Look at www.example.com"
      Then she is told that a message has no link, and hers is kept

  Rule: A gift not accepted yet can be sent again

    Scenario: Sent to the wrong address
      When Julien sends his gift again, to elena.rossi@example.ch
      Then he reads that a new link left, and that the former no longer works

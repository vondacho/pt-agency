@friends
Feature: Receiving a pass as a gift

  A gift's link, received by e-mail, works once. The pass starts the day the gift is accepted: it is never added without
  asking.

  Rule: A client accepts it, and has it at once

    Scenario: A client
      When Bob opens the link of a gift from Alice
      Then he reads that Alice offers him the 10-session group card, and her message
      When he accepts it
      Then he reads in My space that his gift is there

    Scenario: Signing in first
      Given Bob is not signed in
      And Bob opens the link of a gift from Alice
      When he signs in
      Then My space tells him that a gift is waiting
      When he goes to it, and accepts it
      Then he reads in My space that his gift is there

    Scenario: Not now
      Given Bob is not signed in
      And Bob opens the link of a gift from Alice
      When he signs in
      And he closes the message about his gift
      Then My space no longer speaks of it

  Rule: Someone new registers, and has it too

    Scenario: Someone new
      Given Mila opens the link of a gift from Alice
      When she creates her account
      And she gives her birth date, her gender and her address
      Then she reads in My space that her gift is there

  Rule: A link works once

    Scenario: A link already used, from an e-mail in French
      When Bob opens the link of a gift that was accepted already
      Then he is told "Son lien a déjà servi : il ne fonctionne qu’une fois."

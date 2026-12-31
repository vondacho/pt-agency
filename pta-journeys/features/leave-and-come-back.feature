Feature: A client leaves, and comes back

  Clara closes her account by herself, on the site. She is told first what she loses. Her seat goes to the next in line, her
  health answers are erased at once, and her name after two years, unless she comes back.

  Scenario: Clara closes her account, and Alice has her seat
    The class is full, with Clara in it, and Alice is waiting for a seat.

    Given Clara has the only seat of a class, taken from her 10-session card, and Alice waits for one
    When Clara asks to close her account
    Then she reads that her session is back on her card, and that her card can no longer be used
    When she closes it
    Then Alice has the seat
    And Clara is told by e-mail what was cancelled, and how to come back
    When she comes back to the site, and opens her account again
    Then her card has its 10 sessions

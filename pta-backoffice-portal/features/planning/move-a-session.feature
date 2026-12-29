@planning @news
Feature: Moving a session from the back office

  When a session takes place at another time, or elsewhere, whoever booked it is told by e-mail. Dana may add a word.

  Scenario: Another time, with a word
    Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
    When she moves it to 19:00, with the word "See you an hour earlier!"
    Then she was told that the clients are told by e-mail
    And the session is saved

  Scenario: A word with a link is refused
    Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
    When she moves it to 19:00, with the word "All on www.example.com"
    Then she reads that the word holds a link

  Scenario: Nothing the clients need to know
    Given Dana is looking at next week's Small group HIIT, one of a weekly series Alice has booked
    When she changes its note only
    Then the session is saved, without a question

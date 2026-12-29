Feature: Finding an exercise
  Fabien Gérard's library has six exercises of its own. A coach searches it by words, level, or the equipment there is.

  Scenario: By the equipment there is
    When Marco looks for the exercises needing only a mat
    Then he sees the plank alone
    When he clears his search
    Then he sees the whole library

  Scenario: None
    When Marco searches the library for "zumba"
    Then he is told that no exercise matches, not that the library is empty

  Scenario: The library cannot be read
    Given Marco is looking at the library
    And the library cannot be read
    When he searches it for "zumba"
    Then he is told that it is temporarily unavailable, and his search is still there
    When it can be read again, and he tries again
    Then he is told that no exercise matches, not that the library is empty

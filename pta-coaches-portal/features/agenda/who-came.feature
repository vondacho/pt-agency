Feature: Telling who came
  Once a session has started, its coach tells who came.

  Background:
    Given Marco has opened yesterday's Small group HIIT

  Scenario: Calling the roll
    Then nobody was told yet to have come
    When he tells that Alice came, and that Bob did not
    Then he reads "1 came · 1 no-show"

  Scenario: A mistake
    When he tells that Alice came
    And he presses the same answer again
    Then he reads "0 came · 0 no-show · 2 to tell"

  Scenario: It could not be recorded
    When he tells that Alice came
    But who came cannot be recorded any more
    And he tells that Alice did not come
    Then he is told that it was not recorded
    And Alice is still told to have come

  Scenario: The waiting list
    Then he is not asked whether Carla came, who had no seat

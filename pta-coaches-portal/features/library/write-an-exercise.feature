Feature: Writing an exercise
  A coach writes the business's exercises, in the languages they choose, with pictures and a video.

  Scenario: A new one, in two languages
    Given Marco is writing a new exercise
    When he names it "Wall sit", and "La chaise" in French, and saves it
    Then he reads that it is saved, in both languages
    And the wall sit is in the library

  Scenario: Without a name
    Given Marco is writing a new exercise
    When he describes it without a name, and saves it
    Then he is told to give it a name, and what he wrote is still there

  Scenario: Pictures
    Given Marco wrote the wall sit
    When he adds a picture of it
    Then it has a picture
    When he adds a text file instead of a picture
    Then he is told which pictures are accepted, and it still has one
    When he removes the picture
    Then it has no picture any more

  Scenario: Removing it
    Given Marco wrote the wall sit
    When he wants to remove it
    Then he is asked to confirm
    When he confirms
    Then the wall sit is not in the library any more

  Scenario: Held by a pack on offer
    Given Marco is changing the exercise "Farmer's carry"
    When he makes it private
    Then he is told that a pack on offer holds it

  Scenario: Saved, but the library cannot be read
    Given Marco is writing a new exercise
    And the library cannot be read
    When he names it "Wall sit", and "La chaise" in French, and saves it
    Then he reads that it is saved, in both languages

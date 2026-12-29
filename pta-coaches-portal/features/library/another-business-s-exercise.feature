Feature: Another business's exercise
  An exercise another business shares, or sold in a pack, is used as it is: read in full, never changed.

  Scenario: Reading it
    Given Marco uses Lucia's salsa step
    When he opens it from his library
    Then he reads its steps, its video and its two pictures
    And he can change nothing

  Scenario: No longer using it
    Given Marco uses Lucia's salsa step
    When he stops using it
    Then the salsa step is not in the library any more

  Scenario: Bought in a pack
    Given Fabien bought Lucia's pack, with the reggaeton squat jump
    When Marco looks at the library
    Then the reggaeton squat jump is there, bought, and he cannot stop using it

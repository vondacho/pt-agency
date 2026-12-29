Feature: The marketplace
  Businesses share exercises, free. Each is used as it is, and stays theirs, or copied into the library, to change it.

  Scenario: Reading before choosing
    Given Marco is looking at the marketplace
    When he opens the salsa step
    Then he reads its steps, its video and its two pictures

  Scenario: Using it as it is
    Given Marco is looking at the marketplace
    When he chooses to use the salsa step as it is
    Then he reads that it is in his library
    And the library has the salsa step, from Lucia

  Scenario: Copying it
    Given Marco is looking at the marketplace
    When he copies the salsa step
    Then he reads that the copy is his to change
    And the library has the salsa step, private, copied from Lucia

  Scenario: No longer shared
    Given Marco is looking at the marketplace
    When he chooses to use the cumbia, which Lucia has just withdrawn
    Then he is told "This exercise is no longer shared.", and it is not offered any more

  Scenario: The marketplace cannot be read
    Given the marketplace cannot be read
    When Marco opens the marketplace
    Then he is told that the marketplace is temporarily unavailable, and nothing is loading
    When it can be read again, and he tries again
    Then he sees what Lucia shares, and is told nothing more

Feature: Reviewing a client's training profile
  A client tells about their goals and health; a coach checks it, completes it, and picks exercises accordingly.

  Scenario: Profiles waiting for a review
    When Marco looks at the profiles to review
    Then he sees Hugo's, a doctor first, then Julien's

  Scenario: Reviewing
    Given Marco is looking at Julien's profile
    When he adds that Julien's knee is to be taken care of, with a note for the coaches, and marks it reviewed
    Then he reads that his review is saved
    And the profile is marked as reviewed

  Scenario: The client sent new answers meanwhile
    Given Marco is looking at Julien's profile
    And Julien sends new answers meanwhile
    When he writes the note "Start slowly", and marks it reviewed
    Then he is told that the profile changed, and that his review is not saved
    When he shows the new profile
    Then he reads the new answers, and his note "Start slowly" is still there

  Scenario: How the library fits the client
    When Marco looks at Hugo's profile
    Then he is warned that he should see a doctor first, for his knee
    And he reads that 1 exercise suits him, 1 is flagged for his knee, and 4 are above his level or need other equipment

  Scenario: No profile yet
    When Marco looks at Bob's profile
    Then he reads that Bob has not filled it in yet

  Scenario: From a session
    Given Marco has opened tomorrow's Mobility & stretching
    When he opens Alice's profile from there
    Then he finds her programme "Strong back, 6 weeks", assigned

  Scenario: The programmes cannot be read
    Given the programmes cannot be read
    When Marco looks at Alice's profile
    Then he is told that her programmes cannot be read, not that she has none
    When they can be read again, and he tries again
    Then he finds her programme "Strong back, 6 weeks", assigned

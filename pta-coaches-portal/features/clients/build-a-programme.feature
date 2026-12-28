Feature: Building a client's programme
  A coach picks exercises of the library for a client; assigned, the client follows the programme on the site.

  Scenario: For a client
    Given Marco is starting a programme for Hugo, "Back in shape"
    When he looks for an exercise
    Then he finds the push-up first, and the goblet squat flagged for his knee
    When he adds the push-up, in 4 sets of 12 with 90 seconds of rest, and assigns the programme
    Then he reads that the client sees it on the site

  Scenario: Without any exercise
    Given Marco is starting a programme for Hugo, "Back in shape"
    When he assigns the programme
    Then he is told that a programme to follow has exercises
    And it is still a draft

  Scenario: From a template
    Given Marco is looking at Bob's profile
    When he starts a programme from the template "First steps, 4 weeks"
    Then he is writing the draft "First steps, 4 weeks" for Bob

  Scenario: The template cannot be copied
    Given Marco is looking at Bob's profile
    And templates cannot be copied for now
    When he starts a programme from the template "First steps, 4 weeks"
    Then he is told, beside his programmes, that it failed

  Scenario: The client's profile cannot be read
    Given the training profiles cannot be read
    When Marco starts a programme for Hugo
    Then he is warned that the exercises are not checked against his profile
    When the profiles can be read again, and he tries again after writing the title "Back in shape"
    Then he is not warned any more, and the title is still there

  Scenario: The client has no profile
    When Marco starts a programme for Bob
    Then he is warned that Bob has no training profile

  Scenario: Taking it back, then removing it
    Given Marco is looking at Alice's programme
    When he takes it back
    Then it is a draft again
    When he removes it, and confirms
    Then he is back at Alice's profile

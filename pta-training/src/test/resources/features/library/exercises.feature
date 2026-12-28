Feature: A business's exercise library

  Scenario: What an exercise needs
    When Lea searches for exercises a beginner can do with a mat only
    Then she finds none that is harder or needs anything else

  Scenario: Each business has its own
    When Lea looks for Fabien's private exercise
    Then she does not find it

  Scenario: Shown, not hosted
    When Lea adds a YouTube link and a picture to an exercise
    Then the exercise shows both

  Scenario Outline: Refused
    When Lea writes an exercise with <mistake>
    Then it is refused, and she is told why

    Examples:
      | mistake                                |
      | no name                                |
      | a video that is not on YouTube or Vimeo |
      | a text file as its picture             |
      | a seventh picture                      |

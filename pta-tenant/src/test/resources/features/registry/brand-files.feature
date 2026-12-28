Feature: Brand files

  Scenario: A logo
    When Lucia adds her logo
    Then her site shows it, and its size is known

  Scenario: Replaced, then removed
    Given Lucia adds her logo
    When she replaces it, then removes it
    Then her site has no logo

  Scenario: Not a brand file
    When Lucia adds a file named "script.js"
    Then the file is refused, and she is told why

  Scenario Outline: Not what its name says
    When Lucia adds <file>
    Then the file is refused, and she is told why

    Examples:
      | file                                  |
      | a text named "logo.png"               |
      | a "messages.json" that cannot be read |

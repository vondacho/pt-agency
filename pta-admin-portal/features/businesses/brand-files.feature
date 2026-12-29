@console
Feature: The files of a business's brand

  Fabien sent Olga his logo and his colours.

  Scenario: Several at once
    When Olga adds "logo.svg", "theme.css" and "holiday.txt" to Fabien Gérard's brand
    Then she reads that logo.svg was added, that theme.css was added, and that holiday.txt was left out
    And the brand has logo.svg and theme.css

  Scenario: One replaced
    Given Fabien Gérard's brand has "logo.svg"
    When Olga adds "logo.svg" to Fabien Gérard's brand
    Then she reads that logo.svg was replaced
    And the brand has logo.svg

  Scenario: One removed
    Given Fabien Gérard's brand has "logo.svg"
    When Olga removes logo.svg, and is asked whether she really does
    Then the brand still has logo.svg
    When she says so
    Then the brand has no file

  Scenario: They cannot be read
    Given the brand files cannot be read
    When Olga looks at Fabien Gérard's business
    Then she is told that the brand files cannot be read, not that there is none
    When they can be read again, and she asks again
    Then the brand has no file

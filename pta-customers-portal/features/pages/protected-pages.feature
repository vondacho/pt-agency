Feature: Pages that nobody else can use
  The pages show and run their own things only.

  Scenario: Another site shows the page inside its own
    When another site shows Fabien Gérard's site inside its own page, to Lena
    Then the browser shows nothing of it there

  Scenario: A script that is not the portal's
    Given a script was slipped into the page Lena opens
    Then the browser does not run it

  Scenario: The page works as before
    When Lena, who chose the dark mode, opens the page
    Then the page is dark, and drawn with its own styles
    And the browser refused nothing it needs

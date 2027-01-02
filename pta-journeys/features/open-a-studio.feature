Feature: A studio opens

  A business added in the console is ready for its owner, its coach and its clients, each at the business's own
  addresses; the clients of another business see nothing of it.

  Scenario: Studio Nord opens
    Given Olga has registered Studio Nord, and made Sofia its owner
    When Sofia chooses her password from the e-mail she got, adds her phone's app, and opens her back office from there
    And she adds Marco to her team, a venue and a class, and plans it for next week with him
    Then a visitor finds the class on Studio Nord's site
    But it is not on Fabien Gérard's
    And Marco finds it in his agenda at Studio Nord, and at Fabien Gérard's, where it is named as Studio Nord's

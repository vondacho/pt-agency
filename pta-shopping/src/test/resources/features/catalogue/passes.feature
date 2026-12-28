Feature: What a pass opens

  Scenario: A pass opens the sessions it was made for
    Given the group card opens group classes
    Then it opens the bootcamp
    But it does not open personal training

  Scenario: Every theme must be included
    Given a class with the theme "Zumba"
    Then Lucia's card, which includes Zumba, opens it
    But a card for group classes without this theme does not

  Scenario: Personal training has a price for each place
    Given personal training costs 110 francs at home and 70 remotely
    Then both prices are shown, for one hour

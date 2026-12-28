Feature: Finding a business by its address

  Each portal of a business (its site, its back office, its coaches' workspace) has its own addresses.

  Scenario: Each portal at its own address
    Given Studio Nord's site and back office each have an address
    Then each address leads to Studio Nord, for that portal only

  Scenario: However it is written
    Given Studio Nord's site and back office each have an address
    Then its site's address in capitals and with a port leads to Studio Nord too

  Scenario: An unknown address
    Then no business is found at an unknown address

  Scenario: An address already taken
    Given Studio Nord's site and back office each have an address
    When Olga registers "Copycat" at the address of Studio Nord's site
    Then it is refused, and nothing of Copycat is kept

  Scenario: Which address is taken
    Given Studio Nord's site and back office each have an address
    When Olga registers "Copycat" with a free address and a taken one
    Then she is told which one is taken

  Scenario: Two at the same moment
    When two businesses ask for the same address at the same moment
    Then only one gets it

Feature: Demo businesses

  A demo business has made-up content, and can be removed.

  Scenario: Removed with its files
    Given the demo gym has an address and a logo
    When Olga removes it
    Then the gym, its address and its logo are gone

  Scenario: A real business is never removed
    When Olga removes Lucia's business
    Then it is refused, and Lucia's business is still there

  Scenario: A real business does not become a demo one
    When Lucia's business is changed into a demo one
    Then it is refused, and it is still a real one

  Scenario: A demo business does not become a real one
    Given the demo gym has an address and a logo
    When it is changed into a real business
    Then it is refused, and it is still a demo one

  Scenario: Nothing is left for the next one
    Given a file is added to a demo business at the moment it is removed
    When another business is registered under the same short name
    Then it does not have that file

Feature: Registering a business

  Olga runs the platform. Lucia owns one of its businesses.

  Scenario: A new business
    When Olga registers "Studio Nord", paid in euros, speaking German and English
    Then it is open, and its site speaks German first

  Scenario: Without more details
    When Olga registers a business by its name only
    Then it is paid in francs and speaks the platform's five languages

  Scenario: Suspended
    When Olga suspends Lucia's business
    Then the portals are told that it is suspended

  Scenario: Two changes at the same time
    Given Lucia is rewording her site
    When Olga suspends her business, then Lucia saves
    Then her business is still suspended
    And her new words are kept

  Scenario Outline: Refused
    When Olga registers a business with <mistake>
    Then it is refused, and she is told why

    Examples:
      | mistake                                     |
      | no name                                     |
      | a short name that has spaces                |
      | a language the platform does not speak      |
      | a first language that is not one of its own |
      | a currency that is not a three-letter code  |
      | an empty address among its addresses        |
      | an address that cannot exist, like "a..b"   |
      | a link that is not a web address            |

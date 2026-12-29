@console
Feature: The businesses of the platform

  Olga is the platform's operator. She registers the businesses, changes them, and suspends one when she has to.

  Scenario: Every business at a glance
    When Olga looks at the businesses
    Then she sees:
      | business      | status | languages | sign-in |
      | Demo Studio   | Active | EN FR     | Missing |
      | Fabien Gérard | Active | FR EN DE  | Ready   |
      | Lucia Núñez   | Active | FR EN ES  | Ready   |
    And she sees that Fabien Gérard's address is fabien-gerard.localhost

  Scenario: The businesses cannot be read
    Given the registry of businesses does not answer
    When Olga opens the businesses
    Then she is told that the businesses are temporarily unavailable
    When the registry answers again, and she tries again
    Then she finds Fabien Gérard

  Rule: A new business has a slug of its own, for good

    Scenario: A new business
      When Olga registers "Studio Nord" as studio-nord, at studio-nord.example
      Then she is told that Studio Nord is saved
      And Studio Nord can have owners, staff and coaches
      And its customers can sign in at studio-nord.example

    Scenario: A slug already taken
      When Olga registers "Studio Nord" as fabien-gerard, at studio-nord.example
      Then she is told that this slug is another business's
      And what she typed is still there: "Studio Nord", at studio-nord.example
      And Fabien Gérard's business is as before

    Scenario: An address already taken
      When Olga registers "Studio Est" as studio-est, at fabien-gerard.localhost
      Then she is told that another business has the address fabien-gerard.localhost
      And what she typed is still there: "Studio Est", at fabien-gerard.localhost

    Scenario: The refusal in her language
      Given Olga reads French
      When Olga registers "Studio Nord" as fabien-gerard, at studio-nord.example
      Then she reads "Une autre entreprise a déjà cet identifiant."

    Scenario: The sign-in is not ready
      Given the sign-in service does not answer
      When Olga registers "Studio Sud" as studio-sud, at studio-sud.example
      Then she is told that Studio Sud is saved, but its sign-in is not ready
      When the sign-in service answers again, and she saves it again
      Then she is told that Studio Sud is saved
      And Studio Sud can have owners, staff and coaches

  Rule: What the owner words is kept

    Scenario: Another name, another language first
      When Olga renames Demo Studio "Demo Dance", in French first
      Then she is told that Demo Dance is saved
      And its page shows "Demo Dance", in French first

  Rule: A business is suspended knowingly

    Scenario: Suspended, then open again
      When Olga suspends Demo Studio, and says yes
      Then she was told that its three portals close at once
      And Demo Studio is suspended
      When she opens it again
      Then Demo Studio is active

    Scenario: She changes her mind
      When Olga suspends Demo Studio, then says no
      Then nothing was saved

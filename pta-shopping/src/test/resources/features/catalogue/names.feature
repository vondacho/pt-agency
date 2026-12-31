Feature: Every article has a name

  An article is chosen, bought and paid by its name: none is created without one, and none loses it.

  Rule: No name, no article

    Scenario Outline: A new article <name>
      When Lucia creates an article <name>
      Then it is refused, as an article needs a name
      And the shop has nothing new

      Examples:
        | name                    |
        | without a name          |
        | with an empty name      |
        | with spaces for a name  |

  Rule: An article keeps a name

    Scenario Outline: Renamed <how>
      Given the T-shirt is on sale
      When Lucia renames it to <how>
      Then it is refused, as an article needs a name
      And it is still called T-shirt

      Examples:
        | how     |
        | nothing |
        | spaces  |

    Scenario: Only its name is changed, to spaces
      Given the T-shirt is on sale
      When Lucia changes only its name, to spaces
      Then it is refused, as an article needs a name
      And it is still called T-shirt

    Scenario: A change that says nothing of the name
      Given the T-shirt is on sale
      When Lucia changes it without a word about its name
      Then it is still called T-shirt

  Rule: Spaces around a name are not part of it

    Scenario: Typed with spaces around
      When Lucia creates an article called "  Water bottle  "
      Then it is called "Water bottle"

    Scenario: The same name, but for the spaces around
      Given the T-shirt is on sale
      When Lucia creates another T-shirt, with spaces around its name
      Then it is refused, as there is one of that name

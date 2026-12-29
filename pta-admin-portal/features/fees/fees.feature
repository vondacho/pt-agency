@console
Feature: What the platform earns

  The businesses are paid online; the platform keeps a fee, and gives it back with a refund.

  Scenario: A month
    When Olga looks at the fees of October 2026
    Then she sees what each business took:
      | business      | payments | taken      | refunded   | platform keeps |
      | Fabien Gérard | 2        | CHF 359.00 | CHF 139.00 | CHF 2.20       |
      | Lucia Núñez   | 1        | €50.00     | €0.00      | €0.50          |
    And she reads "The platform keeps CHF 2.20 and €0.50."

  Scenario: Nothing in the period
    When Olga looks at the fees of September 2026
    Then she is told that nothing was taken online

  Scenario: They cannot be read
    Given the payments do not answer
    When Olga looks at the fees of October 2026
    Then she is told that the payments are temporarily unavailable

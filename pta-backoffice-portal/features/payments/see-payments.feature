@payment
Feature: What clients paid

  The owner reads on one page what was paid online, and what was given back.

  Rule: The owner sees every payment made online, the latest first

    Scenario: Payments and refunds
      When Fabien looks at the payments
      Then he sees what was paid:
        | paid       | by                       | for                        | amount     | state                |
        | 5 Dec 2026 | Alice Martin             | 10-session group card      | CHF 220.00 | Paid                 |
        | 4 Dec 2026 | Nora Fischer             | Personal training          | CHF 90.00  | Refunded 4 Dec 2026  |
        | 3 Dec 2026 | Alice Martin             | Monthly group pass         | CHF 139.00 | Being refunded       |
        | 2 Dec 2026 | Lucia Núñez              | Mobility at home, on video | CHF 49.00  | Paid                 |
        | 1 Dec 2026 | A member of the team     | 10-session group card      | CHF 220.00 | Paid                 |

    Scenario: From a payment to the client
      Given Fabien looks at the payments
      When he opens the client who paid for the group card
      Then he is on Alice Martin's page

    Scenario: Nothing paid yet
      Given nobody has paid online yet
      When Fabien looks at the payments
      Then he reads that no payment was made online yet

  Rule: The business's money is its owner's

    Scenario: The staff
      When Dana looks at the payments
      Then she reads whether clients can pay online, and no payment

  Rule: What cannot be read is said

    Scenario: The payments cannot be read
      Given the payments cannot be read
      When Fabien looks at the payments
      Then he is told that they are unavailable, not that there are none

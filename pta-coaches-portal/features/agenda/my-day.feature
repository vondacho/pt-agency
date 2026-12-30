Feature: A coach's day
  A coach sees the sessions they lead, whatever the business.

  Marco coaches for Fabien Gérard. Léa coaches for Fabien Gérard and for Lucia Núñez.

  Scenario: The day's sessions
    When Marco looks at his agenda
    Then he sees tonight's sessions in their order:
      | time        | session               | place     | seats  |
      | 19:00–20:00 | Mobility & stretching | Studio A  | 1 / 12 |
      | 20:00–21:00 | Small group HIIT      | Studio B  | 1 / 5  |
      | 21:00–22:00 | Bootcamp              | City park | 2 / 20 |

  Scenario: The month, then one of its days
    Given Marco is looking at his agenda
    When he looks at the month, and opens today
    Then he sees 3 sessions
    When he looks at the week
    And he leaves the agenda, and comes back to it
    Then he still sees the week

  Scenario: A day without sessions
    When Marco looks at a day when he leads nothing
    Then he reads that there is no session this day

  Scenario: Two businesses
    When Léa looks at her agenda
    Then she sees "Mobility & stretching" of Fabien Gérard, then "Zumba Gold" of Lucia Núñez

  Scenario: A training by video
    When Marco opens tomorrow's online training
    Then he reads once that it is online

  Scenario: The agenda cannot be read
    Given the sessions cannot be read
    When Marco opens his agenda
    Then he is told that his agenda is unavailable, not that he has no session

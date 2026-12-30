Feature: Who comes to a session
  A coach knows who comes and how to reach them, in their own sessions only.

  Scenario: Before the session
    When Marco opens tomorrow's Mobility & stretching
    Then he reads who comes:
      | client        | booking      |
      | Alice Martin  | Booked       |
      | Bob Keller    | Booked       |
      | Carla Bianchi | Waiting list |
    And he can call Alice, write to her, and reads the business's note about her
    And he cannot tell yet who came

  Scenario: The minimum is not reached yet
    When Marco opens the Bootcamp of the day after tomorrow
    Then he reads that Hugo's pass is to be confirmed, and that the minimum of 3 is not reached

  Scenario: Finding the place
    When Marco opens tomorrow's Mobility & stretching
    Then he reads the address and how to get in
    And he can show the venue on the map

  Scenario: A client who left since
    Given Alice closed her account
    When Marco opens yesterday's Small group HIIT
    Then he reads that a former client came, and not that it was Alice

  Scenario: The clients cannot be read
    Given the clients cannot be read
    When Marco opens tomorrow's Mobility & stretching
    Then the 3 participants are still there, without their names

  Scenario: Another coach's session
    When Marco opens a session that Léa leads
    Then he reads that this session is not in his agenda

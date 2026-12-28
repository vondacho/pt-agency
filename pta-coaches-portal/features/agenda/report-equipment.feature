Feature: Reporting equipment
  A coach tells the business's staff what was damaged or missing in a session.

  Scenario: Something damaged
    Given Marco has opened yesterday's Small group HIIT
    Then he reads that it needs 2 yoga mats
    When he reports 2 damaged yoga mats
    Then he is thanked, the staff will see to it

  Scenario: An online session
    When Marco opens tomorrow's online training
    Then no equipment is told

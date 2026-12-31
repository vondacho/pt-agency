Feature: The functional documentation
  For whoever wants to know what the platform does: every scenario, by capability, on pages to read in a browser. They are
  made from the scenarios themselves.

  Rule: It says what the scenarios say

    Scenario: A capability brings together what several parts do
      Given clients book on the site, and the bookings' service keeps their bookings
      And both are placed under "Booking sessions"
      When the documentation is made
      Then its first page lists "Booking sessions", with 2 features and 3 scenarios
      And the page of "Booking sessions" leads to both, and says where each happens

    Scenario: A feature, as it is written
      Given a feature with an introduction, rules, a background, a table and examples
      When the documentation is made
      Then its page shows all of them, in their order
      And it leads to the file it comes from

    Scenario: Looking for something
      Given clients book on the site, and the bookings' service keeps their bookings
      When a reader looks for "waiting list" among all the scenarios
      Then only the scenarios that speak of it are left

  Rule: It can be read anywhere

    Scenario: Without the Internet
      Given clients book on the site, and the bookings' service keeps their bookings
      When it is opened on a computer that is offline
      Then every link leads to a page that is there, and nothing was asked from the Internet

    Scenario: On a phone
      Given a feature with an introduction, rules, a background, a table and examples
      When it is opened on a phone
      Then every page fits its screen

  Rule: It is never behind

    Scenario: A new feature placed nowhere
      Given a feature that is under no capability
      When the documentation is made
      Then it is refused, and the feature is named

    Scenario: A feature that is gone
      Given a capability names a feature that no longer exists
      When the documentation is made
      Then it is refused, and the feature is named

    Scenario: A scenario changed, not the documentation
      Given the documentation was made
      When a scenario changes, and the documentation is checked
      Then the pages that are behind are named

    Scenario: Nothing changed
      Given the documentation was made
      When the documentation is checked
      Then nothing is behind

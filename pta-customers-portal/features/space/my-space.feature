@passes @payment
Feature: My space

  What a client has at the business, on one page: their next bookings, their passes, what they paid online.

  Rule: A pass tells whether it can still be used

    Scenario: A used-up card
      When Carla looks at My space
      Then she reads that her 10-session group card is used up, and can buy another one

  Rule: What cannot be read does not hide the rest

    Scenario: A service does not answer
      Given the payments cannot be read
      When Alice looks at My space
      Then she sees her next bookings and her Unlimited pass

  Rule: The business writes in my language

    Scenario: The site remembers my language for its e-mails
      When Alice looks at My space
      And she switches the site to German
      Then the business writes to her in German from now on

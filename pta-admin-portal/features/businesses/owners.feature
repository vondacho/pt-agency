@console
Feature: Who owns a business

  Olga names the owners. The coaches and the staff are the owners' to add, in their back office.

  Scenario: A new owner
    When Olga makes nina@example.ch an owner of Fabien Gérard's business
    Then she is told that nina@example.ch was sent an e-mail
    And nina@example.ch is an owner, and has not accepted yet
    And nina@example.ch has been invited once

  Scenario: Someone who has an account
    When Olga makes lucia@example.ch an owner of Fabien Gérard's business
    Then she is told that lucia@example.ch has an account already
    And lucia@example.ch is an owner
    And Lucia still owns her own business, with the same password

  Scenario: Someone who works there already
    When Olga makes marco@example.ch an owner of Fabien Gérard's business
    Then marco@example.ch is an owner and a coach

  Scenario: The invitation does not leave
    Given no e-mail leaves
    When Olga makes nina@example.ch an owner of Fabien Gérard's business
    Then she is told that the e-mail to nina@example.ch did not leave
    When e-mails leave again, and she sends the invitation again
    Then nina@example.ch has been invited once

  Scenario: An address which was never confirmed
    When Olga makes eve@example.ch an owner of Fabien Gérard's business
    Then she is told that this address was never confirmed
    And eve@example.ch does not work there

  Scenario: Coaches and staff are the owners' to add
    When Olga looks at Fabien Gérard's business
    Then she sees who works there:
      | who                 | what  |
      | dana@example.ch     | staff |
      | fabien@example.ch   | owner |
      | marco@example.ch    | coach |
    And she can remove fabien@example.ch only

  Rule: A business keeps one owner at least

    Scenario: The last owner
      When Olga removes fabien@example.ch
      Then she is told to add another owner first
      And fabien@example.ch is an owner

    Scenario: One of two
      Given lucia@example.ch owns Fabien Gérard's business too
      When Olga removes fabien@example.ch, and says yes
      Then fabien@example.ch does not work there

    Scenario: She changes her mind
      Given lucia@example.ch owns Fabien Gérard's business too
      When Olga removes fabien@example.ch, then says no
      Then fabien@example.ch is an owner

    Scenario: It cannot be done now
      Given lucia@example.ch owns Fabien Gérard's business too
      And Olga is typing another name for it: "Fabien & Co"
      When the sign-in service stops answering, and she removes fabien@example.ch, and says yes
      Then she is told that the sign-in service is temporarily unavailable
      And fabien@example.ch is an owner
      And the name she typed is still there: "Fabien & Co"

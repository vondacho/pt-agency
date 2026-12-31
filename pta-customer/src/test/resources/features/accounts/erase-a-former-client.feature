@accounts
Feature: Forgetting who left long ago

  Two years after an account was closed, unless it was opened again, everything that tells who the client was is erased:
  their name, birth date, address, e-mail, phone and notes, and their name on what they offered. What they bought stays, as
  nobody's: the business's figures do not change. Who asks for it is forgotten sooner: the owner sees to it.

  Background:
    Given Alice Quenouille is a client, with 6 sessions left on her pass
    And she offered Carol a pass, with the words "From your friend Quenouille"
    And she invited Dora
    And she received a pass from Bob, with the words "For you, dear Quenouille"

  Rule: Two years, not a day less

    Scenario: Two years later
      Given she closed her account two years ago
      When the business forgets its former clients
      Then nothing it keeps says who she was
      And the business still counts her, without a name, and her pass
      And pta-booking and pta-training have been told to forget her

    Scenario: A day too soon
      Given she closed her account two years ago, but for a day
      When the business forgets its former clients
      Then it still knows who she was

    Scenario: She came back meanwhile
      Given she closed her account two years ago, and opened it again since
      When the business forgets its former clients
      Then it still knows who she was
      And she can book with her pass again

    Scenario: pta-booking does not answer that day
      Given she closed her account two years ago
      And pta-booking does not answer
      When the business forgets its former clients
      Then nothing it keeps says who she was
      And pta-booking is still to be told
      When pta-booking answers the next day
      Then pta-booking and pta-training have been told to forget her

  Rule: Sooner, when the owner says so

    Scenario: She asks to be forgotten, days after she left
      Given her account is closed
      When the owner has her forgotten at once
      Then nothing it keeps says who she was
      And the business still counts her, without a name, and her pass
      And pta-booking and pta-training have been told to forget her

    Scenario: Her account is open
      When the owner has her forgotten at once
      Then it is refused, as her account is to be closed first
      And it still knows who she was

    Scenario: What closing changes is not done yet
      Given pta-booking does not answer
      And her account is closed
      When the owner has her forgotten at once
      Then it is refused, as her account is still being closed
      And it still knows who she was

    Scenario: pta-booking does not answer when she is forgotten
      Given her account is closed
      And pta-booking does not answer
      When the owner has her forgotten at once
      Then nothing it keeps says who she was
      And pta-booking is still to be told
      When pta-booking answers the next day
      Then pta-booking and pta-training have been told to forget her

    Scenario: Asked twice
      Given her account is closed
      When the owner has her forgotten at once
      And the owner has her forgotten at once
      Then nothing it keeps says who she was

  Rule: There is no way back

    Scenario: The account is nobody's
      Given she was forgotten
      When the owner opens it again
      Then it is refused, as nobody is known by it any more
      When the owner writes a name on it
      Then it is refused, as nobody is known by it any more

    Scenario: She comes back as someone new
      Given she was forgotten
      When she signs up again
      Then she is a new client, with the same name and e-mail address
      And she may buy the trial, as anyone new

    Scenario: Something still comes for her pass
      Given her booking for Monday's class is confirmed
      And she was forgotten
      When the business cancels the class
      Then the business still counts her, without a name, and her pass with 6 sessions

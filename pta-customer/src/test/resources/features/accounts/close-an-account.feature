@accounts
Feature: Closing an account

  A client leaves the business, or the owner closes their account. It is closed at once; pta-booking cancels their
  sessions to come (its own scenarios tell how) and pta-training erases their health answers.

  Rule: The client knows what they lose before closing

    Scenario: Alice still has bookings, a pass and an invitation
      Given clients may invite
      And Alice invited Carol
      And she has 6 sessions left on a pass, and two sessions booked
      When she wants to close her account
      Then she reads that one session is too late to cancel, and that the other goes back on her pass
      And she reads that her pass and her invitation are of no use any more
      And she reads that her name is kept for two years
      And nothing is closed until she confirms

    Scenario: Her subscription is unlimited
      Given Alice has a yearly subscription
      When she wants to close her account
      Then she reads which sessions are cancelled, not that something is given back

    Scenario: The planning does not answer
      Given Alice has 6 sessions left on her pass
      And pta-booking does not answer
      When she wants to close her account
      Then she reads that her pass is of no use any more, and that her sessions are not known

    Scenario: The planning keeps her waiting
      Given Alice has 6 sessions left on her pass
      And pta-booking keeps everyone waiting
      When she wants to close her account
      Then she reads that her pass is of no use any more, and that her sessions are not known
      And she did not wait more than 6 seconds

  Rule: Closed at once, the rest as soon as possible

    Scenario: The planning keeps her waiting while she closes it
      Given Alice has 6 sessions left on her pass
      And pta-booking keeps everyone waiting
      When she closes her account
      Then it is closed
      And she did not wait more than 6 seconds

    Scenario: Alice closes her account
      Given Alice has 6 sessions left on her pass
      When she closes her account
      Then it is closed
      And her sessions are cancelled and her health answers erased

    Scenario: The planning does not answer yet
      Given Alice has 6 sessions left on her pass
      And pta-booking does not answer
      When she closes her account
      Then it is closed
      And she is not told yet
      When pta-booking answers again
      Then her sessions are cancelled and her health answers erased
      And she gets one e-mail which tells her so

    Scenario: She came back before the planning answered
      Given Alice has 6 sessions left on her pass
      And pta-booking does not answer
      When she closes her account
      And she opens it again
      And pta-booking answers again
      Then what she had booked before is cancelled all the same
      And she gets no e-mail

    Scenario: The mail server is down
      Given Alice has 6 sessions left on her pass
      And no e-mail can be sent
      When she closes her account
      Then it is closed
      When e-mails can be sent again
      Then she gets one e-mail which tells her so

    Scenario: Closed twice
      Given Alice has 6 sessions left on her pass
      When she closes her account
      And the owner closes it
      Then it was closed by herself
      And she gets one e-mail which tells her so

  Rule: A closed account does nothing

    Scenario Outline: Refused
      Given Alice has 6 sessions left on her pass
      And her account is closed
      When she wants to <do>
      Then it is refused, as her account is closed

      Examples:
        | do                       |
        | book a session           |
        | buy a pass               |
        | ask for a pass           |
        | invite a friend          |
        | offer a pass             |
        | use a gift               |
        | be given a free pass     |

    Scenario: What she waited for is not waited for any more
      Given Alice asked for a monthly pass
      When she closes her account
      Then the business has no request from her

    Scenario: She was paying
      Given Alice has 6 sessions left on her pass
      And her account is closed
      When a payment she had started is received
      Then she holds what she paid for

    Scenario: The people she invited
      Given clients may invite
      And Alice invited Carol
      When she closes her account
      Then Carol's invitation is of no use any more

    Scenario: The pass she offered
      Given Alice offered Carol a pass, and paid it
      When she closes her account
      Then Carol can still use her gift

  Rule: Who closed it decides who opens it again

    Scenario: Closed by herself
      Given Alice has 6 sessions left on her pass
      And her account is closed
      When she opens it again
      Then she can book with her pass again

    Scenario: Closed by the owner
      Given Alice has 6 sessions left on her pass
      And the owner closed her account
      When she opens it again
      Then it is refused, as only the business opens it again
      When the owner opens it again
      Then she can book with her pass again

  Rule: One e-mail tells them

    Scenario: Closed by herself
      Given Alice has 6 sessions left on her pass
      And she uses the site in English
      When she closes her account
      Then she reads that her account is closed as she asked, and how to come back
      And she reads what became of her two sessions
      And she reads what is erased, and what is kept until when

    Scenario: Closed by the owner, in her language
      Given Alice has 6 sessions left on her pass
      And she uses the site in German
      When the owner closes it
      Then she reads in German that only the business can open it again

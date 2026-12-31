@closing
Feature: Closing a client's account

  A client asks at the desk to leave, or the business does not want them back: the owner closes their account. What it
  changes for them is said first.

  Rule: Only the owner closes a client's account

    Scenario: Fabien closes Alice's account
      Given Fabien is looking at Alice, one of his clients
      When he closes her account
      Then he was told that 2 sessions are cancelled, one of them too late to be given back
      And Alice is no longer among the clients
      And she is among the closed accounts

    Scenario: He changes his mind
      Given Fabien is looking at Alice, one of his clients
      When he starts closing her account, then keeps it open
      Then Alice is still among the clients

    Scenario: Dana is of the staff
      When Dana looks at Alice, one of the clients
      Then she cannot close her account

  Rule: What the owner closed, the owner opens again

    Scenario: Emma comes back to the desk
      Given Fabien is looking at Emma, whose account he closed
      When he opens her account again
      Then he is told that it is open again

  Rule: Who a former client was is the owner's to know

    Scenario: Dana finds a former client
      When Dana looks at Emma, whose account Fabien closed
      Then she reads "Former client", and neither her name nor her e-mail address

  Rule: Who asks to be forgotten is, without waiting two years

    Scenario: Alice asks for it, days after she left
      Given Fabien is looking at Alice, whose account he has closed
      When he has who she was erased
      Then he was told that her steel bottle is still to be collected, and that there is no way back
      And he reads "Former client", and neither her name nor her e-mail address

    Scenario: He would rather have her collect her bottle first
      Given Fabien is looking at Alice, whose account he has closed
      When he starts erasing who she was, then does not
      Then he still reads who she is

    Scenario: Her account is open
      When Fabien looks at Alice, one of the clients
      Then he may close her account, but not erase who she is

    Scenario: What is still to be collected cannot be read
      Given what is to be collected cannot be read
      And Fabien is looking at Alice, whose account he has closed
      When he starts erasing who she was
      Then he is told to check what is still to be collected first

    Scenario: Dana would erase it
      When Dana looks at Emma, whose account Fabien closed
      Then she cannot erase who she was

  Rule: Two years later, who they were is nobody's to know

    Scenario: Fabien looks at who left long ago
      When Fabien looks at the closed accounts
      Then he finds a "Former client" among them
      When he looks at the former client
      Then he reads that who they were is erased, and still the card they had, 7 of its 10 sessions used
      And he cannot open the account again

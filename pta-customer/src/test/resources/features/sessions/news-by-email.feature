@news
Feature: News of a session, by e-mail

  A client whose session is cancelled or moved, who gets a seat from the waiting list or whose session is confirmed is
  told by e-mail. Which clients, and when, is pta-booking's to say.

  Rule: In the client's language

    Scenario: The language they use on the site
      Given Alice last used the site in German
      When her class is cancelled
      Then she gets the e-mail in German

    Scenario: Not known yet, or no longer offered
      Given the business speaks French first
      And nobody knows Bob's language
      When his class is cancelled
      Then he gets the e-mail in French

  Rule: The client reads all there is to know

    Scenario: A class cancelled, with a word from the business
      When Alice's class, booked with her pass, is cancelled with the word "Léa is ill, sorry!"
      Then she reads which class it was, and that it is back on her pass
      And she reads "Léa is ill, sorry!"
      And the answer she writes goes to the business

    Scenario: A class moved
      When Alice's class is moved to another day and place
      Then she reads when and where it was, and when and where it is now
      And she reads until when she can still cancel it

    Scenario: A seat from the waiting list
      When Alice gets a seat from the waiting list
      Then she reads that she has a place

    Scenario: A class confirmed
      When enough people have signed up for Alice's class
      Then she reads that it takes place

    Scenario: Another coach
      When another coach, Marco, is given Alice's personal training with the word "Léa is ill, sorry!"
      Then she reads that Marco leads it, and when and where it is
      And she reads "Léa is ill, sorry!"

    Scenario: Another time and another coach
      When Alice's personal training is moved to another day, with another coach, Marco
      Then she reads in the same e-mail when and where it was, and that Marco leads it now

  Rule: Once, and in time to be useful

    Scenario: The news comes twice
      When the same news of Alice's class comes twice
      Then she gets one e-mail

    Scenario: The mail server is down
      Given the mail server refuses e-mails
      When Alice's class of this evening is cancelled
      And the mail server is back
      Then she gets the e-mail

    Scenario: Too late
      Given the mail server was down until Alice's class had started
      Then she gets no e-mail about it

    Scenario: A demonstration business
      When a class of a demonstration business is cancelled
      Then no e-mail leaves

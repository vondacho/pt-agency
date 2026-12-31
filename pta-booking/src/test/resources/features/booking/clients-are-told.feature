@booking @news
Feature: Clients are told when their session changes

  pta-booking says who is to be told what; pta-customer writes the e-mail, in the client's language.

  Rule: The business cancels

    Scenario: Everyone who was to come is told, with a word from the business
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When the business cancels Monday's class, saying "Léa is ill, sorry!"
      Then Alice is told that it is cancelled and that her session is back on her pass
      And Nora is told that it is cancelled, and that nothing was charged
      And both read "Léa is ill, sorry!"

    Scenario: Paid online
      Given Bob has paid online for his personal training
      When the business cancels his personal training
      Then Bob is told that it is cancelled and that his payment is being refunded

    Scenario: The rest of a series
      Given Alice has booked the next three classes of a weekly series
      When the business cancels the second one and those after
      Then Alice is told once, of both classes

    Scenario: A class already given
      Given Alice and Nora have booked today's class with their passes
      When the business cancels today's class
      Then nobody is told

    Scenario Outline: What the business cannot write
      Given Alice has booked Monday's class with her pass
      When the business cancels Monday's class with a word <that>
      Then the word is refused, and the class is still planned
      And nobody is told

      Examples:
        | that              |
        | holding a link    |
        | that is too long  |

    Scenario: The service stops halfway
      Given Alice has booked Monday's class with her pass
      And the service stops as soon as it has cancelled a session
      When the business cancels Monday's class, saying "Léa is ill, sorry!"
      And the service is back
      Then Alice is told that it is cancelled and that her session is back on her pass

  Rule: The business moves a session

    Scenario Outline: What makes the client come elsewhere, or at another time
      Given Alice has booked Monday's class at the studio, in room 1
      When the business changes its <what>, saying "See you there!"
      Then Alice is told what it was and what it is now
      And she reads "See you there!"

      Examples:
        | what  |
        | day   |
        | time  |
        | venue |
        | room  |

    Scenario: The rest of a series
      Given Alice has booked the next three classes of a weekly series
      When the business moves the second one and those after to 20:00
      Then Alice is told once, of both classes moved

    Scenario: Anything else
      Given Alice has booked Monday's class at the studio, in room 1
      When the business changes its title, its note, its coach and its number of seats
      Then nobody is told

  Rule: Someone else leads a personal training

    A client expects one person, sometimes at their home. In a class, another coach is no news.

    Scenario: Another coach, with a word from the business
      Given Bob has booked a personal training with Nina, at his home
      When the business gives it to Tom, saying "Nina is ill, sorry!"
      Then Bob is told that Tom leads it now
      And he reads "Nina is ill, sorry!"

    Scenario: The coach left the business
      Given Bob has booked a personal training with Nina, at his home
      When Nina leaves
      Then nobody is told
      When the business gives it to Tom
      Then Bob is told that Tom leads it now

    Scenario: Another day and another coach
      Given Bob has booked a personal training with Nina, at his home
      When the business moves it to the next day and gives it to Tom
      Then Bob is told once, of the day and of Tom

    Scenario: A word with a link
      Given Bob has booked a personal training with Nina, at his home
      When the business gives it to Tom, saying "All on www.example.com"
      Then the word is refused, and Nina still leads it

  Rule: A seat, or enough people

    Scenario: A seat from the waiting list
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When Alice cancels her booking
      Then Nora is told that she has a seat
      And Alice is not told: she did it herself

    Scenario: The business adds a seat
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When the business adds a seat to it
      Then Nora is told that she has a seat
      And Alice is not told: nothing changed for her

    Scenario: The class is confirmed
      Given Monday's class takes place from two participants, and Alice is pre-booked
      When Nora books it
      Then Alice is told that it takes place
      And Nora is not told: she reads it on her screen

    Scenario: A seat, but not enough people yet
      Given Alice has booked Monday's class, which has a single seat
      And Nora is on its waiting list
      When the business makes it a class of ten seats, which takes place from three participants
      Then Nora is told that she has a seat, and that the class is still to be confirmed
      And Alice is not told: nothing changed for her

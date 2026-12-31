@planning @appointments
Feature: Personal trainings in the business's agenda

  A client books a personal training in a free slot of a coach: at home, at the gym or online. The business reads all of
  them in its agenda, and may give one another time or another coach. The rest is what the client chose.

  Rule: The business sees them all, a client only their own

    Scenario: Who booked it
      Given Bob has booked a personal training with Nina, at his home
      Then the business reads it in its agenda, booked by Bob
      And Alice reads nothing of it

    Scenario: Being paid
      Given a personal training with Nina is kept for Bob, who is paying for it
      Then the business reads in its agenda until when it is kept for Bob

    Scenario: Never paid
      Given a personal training with Nina was kept for Bob, who did not pay in time
      Then the business no longer reads it in its agenda

  Rule: What the client chose stays

    Scenario: Another day
      Given Bob has booked a personal training with Nina, at his home
      When the business moves it to the next day, with another title, another place and more seats
      Then it takes place the next day, with its title, at Bob's home, for him alone

  Rule: Nothing changes while the client is paying

    Scenario Outline: The business has to wait
      Given a personal training with Nina is kept for Bob, who is paying for it
      When the business <does it>
      Then it is refused: it is being paid
      And Bob can still pay for it

      Examples:
        | does it                   |
        | moves it                  |
        | gives it another coach    |
        | cancels it at that moment |

  Rule: Nobody waits for a coach who will not come

    Scenario: The coach leaves
      Given Bob has booked a personal training with Nina, at his home
      And Tom makes home visits there, and Marie does not
      When Nina leaves
      Then Tom is proposed for it, and Marie is not

    Scenario: The coach leaves while the client is paying
      Given a personal training with Nina is kept for Bob, who is paying for it
      When Nina leaves
      Then nobody is proposed for it yet
      And Bob can still pay for it
      And coaches are proposed for it

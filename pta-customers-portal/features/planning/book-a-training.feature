@planning @passes @payment
Feature: Booking a training in a free slot of the coach

  A personal training has no date of its own: clients choose where it takes place and one of Léa's free slots, then book
  it with their pass, or pay for it alone.

  Rule: The slot is booked at once with a pass

    Scenario: With a subscription
      Given Alice is choosing a slot for a remote training next week
      When she books the slot at 14:00 with her pass
      Then she reads that it is booked, at 14:00, online

    Scenario: Taken meanwhile
      Given Alice is choosing a slot for a remote training next week
      When she books the slot at 17:00, which somebody has just taken
      Then she is told that it was just taken
      And she sees the free slots again, without the one at 17:00

  Rule: Without a pass, a training is paid for alone, its slot kept meanwhile

    Scenario: Paying for one training
      Given Bob is choosing a slot for a remote training next week
      When he goes to pay for the slot at 15:00, and pays
      Then he reads that his training is booked

    Scenario: Leaving without paying
      Given Bob is choosing a slot for a remote training next week
      When he goes to pay for the slot at 16:00, and leaves without paying
      Then he is told that nothing was charged and that the slot is free again
      And he can choose the slot at 16:00 again

  Rule: What is asked and offered reads well

    Scenario: The week, in words
      Given Alice is choosing a slot for a remote training next week
      Then she reads which week it is, as "Week of 4 January"

    Scenario: The address of a training at home
      When Alice asks for a training at home
      Then she sees the street, the postcode and the town, each in its own place

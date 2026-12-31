@planning @appointments
Feature: Personal trainings in the back office

  Clients book personal trainings by themselves, in a coach's free slots. Dana, of the staff, reads them among the
  classes, sees which one has nobody to lead it any more, and gives it to someone.

  Rule: The planning shows them all

    Scenario: Among the classes
      When Dana looks at next week's planning
      Then she reads the personal trainings of Nora, at home, and of Alice, at the gym, beside the Small group HIIT
      And where Nora lives is not in the planning

    Scenario: One or the other
      Given Dana is looking at next week's planning
      When she shows the personal trainings only
      Then she reads three personal trainings, and no class
      When she shows the classes only
      Then she reads the Small group HIIT, and no personal training

    Scenario: The names cannot be read
      Given the clients' names cannot be read
      When Dana looks at next week's planning
      Then she reads three personal trainings, without a name

  Rule: Whose coach left gets another one, and knows it

    Scenario: Someone else, with a word
      Given Nora's personal training has nobody to lead it any more
      When Dana gives it to Marco, with the word "Léa is ill, sorry!"
      Then she was told that Nora hears of it by e-mail
      And Marco leads it

    Scenario: A word with a link
      Given Nora's personal training has nobody to lead it any more
      When Dana gives it to Marco, with the word "All on www.example.com"
      Then she reads that the word holds a link
      And nobody leads it yet

  Rule: What the client chose is not the business's to change

    Scenario: Another hour
      Given Dana is looking at Nora's personal training
      Then she reads where Nora lives, and can only change when, with whom and the note
      When she moves it to 11:00, with the word "See you a little later!"
      Then she was told that the clients are told by e-mail
      And the session is saved

    Scenario: A client is paying
      When Dana looks at next week's planning
      Then she reads that one is being paid
      When she opens it
      Then she reads that it is being paid, and can neither change nor cancel it

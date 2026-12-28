@training
Feature: My training profile

  A client tells their coach what they want, how much they train, and what to take care of. These are health data: they
  need consent, only the business's coaches read them, and the client may erase them. Alice's profile was reviewed by her
  coach, Julien's waits; Bob and Carla have none.

  Rule: Every health question is answered, and consent given

    Scenario: The first time
      Given Bob is filling in his training profile
      When he sends it
      Then he is told "Please answer every health question."
      When he answers no to every health question, and sends it
      Then he is told "Please give your consent to the processing of your health data."
      When he gives his consent, and sends it
      Then he reads that his coach will look at it

    Scenario: A yes to a health question
      Given Carla is filling in her training profile
      When she answers yes to a health question
      Then she is advised to ask her doctor first

  Rule: An answer that is not possible is told before sending

    Scenario: Twenty sessions a week
      Given Carla is filling in her training profile
      When she answers no to every health question, gives her consent, and wants to train 20 times a week
      Then she is told "Between 1 and 14 sessions a week, please."
      And her answers are still there

  Rule: The client reads what their coach kept, not the coach's own notes

    Scenario: Reviewed, for sessions of forty minutes
      When Alice looks at her training profile
      Then she reads when her coach reviewed it, and nothing of the coach's notes
      And she reads that her sessions last 40 minutes

  Rule: It can be erased at any time

    Scenario: Erasing it
      Given Julien is looking at his training profile
      When he erases it, and confirms
      Then he finds an empty profile, which asks for his consent again

  Rule: The coach's programme is there to follow

    Scenario: Her programme
      When Alice looks at her programme
      Then she reads its sessions, with the sets, the load and the rest of each exercise

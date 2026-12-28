@friends
Feature: Choosing a reward

  Whoever brings a new client is thanked with a free session of their choice, told by e-mail. Alice and Hugo have one to
  choose; Hugo still has a free Bootcamp.

  Rule: The free session is chosen in My space, then booked within a month

    Scenario: A free session for a friend who came
      When Alice comes to choose her reward, and takes the HIIT
      Then she reads that the HIIT is hers, to book within a month

    Scenario: A free pass for that session already held
      When Hugo comes to choose his reward, and takes the Bootcamp
      Then he is told that he still holds a free pass for it, and to choose another one

  Rule: Who comes to choose is never left without an answer

    Scenario: The rewards cannot be read
      Given the rewards cannot be read
      When Hugo comes to choose his reward
      Then he is told that his rewards cannot be read
      When they can be read again, and he tries again
      Then he can choose his free session

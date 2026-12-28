Feature: What is on sale

  Rule: An article is sold on its days only

    Scenario: On sale now
      Given a pass sold from last week to next week
      Then it is on sale

    Scenario: Not yet, or no longer
      Given a pass sold from next week, and another sold until last week
      Then neither is on sale
      But the owner still finds both among the articles

  Rule: A closed article is no longer sold

    Scenario: The owner closes an article
      Given the monthly pass is on sale
      When Lucia closes it
      Then it is no longer on sale, from now on
      And those who hold it can still see what it is

    Scenario: It had already ended
      Given a pass whose sale ended last month
      When Lucia closes it
      Then it is still not on sale

    Scenario: It was not on sale yet
      Given a pass to be sold from next month
      When Lucia closes it
      Then it will not be on sale next month

  Rule: Each article has its own name

    Scenario: The name is taken
      Given Lucia sells "Zumba Gold"
      When she creates another article named "zumba gold"
      Then it is refused, as the name is taken

    Scenario: Another business may use it
      Given Lucia sells "Zumba Gold"
      When Fabien creates an article named "Zumba Gold"
      Then it is created

    Scenario: A closed article keeps its name
      Given Lucia closed "Summer pass"
      When she creates another article named "Summer pass"
      Then it is refused, as the name is taken

    Scenario: The same article is created twice at once
      When Lucia creates "Zumba Kids" in two tabs at the same time
      Then there is one "Zumba Kids"

  Rule: A price is never negative

    Scenario: A price below zero
      When Lucia creates a pass at -5 francs
      Then it is refused

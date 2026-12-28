@shop
Feature: My purchases

  Videos, files and packs of exercises bought online are the client's to open, for good. Hugo bought a video course and a
  pack of exercises; Carla bought nothing.

  Rule: What was bought opens here

    Scenario: A video course and a pack of exercises
      When Hugo looks at his purchases
      Then he can open his video course
      And he reads the exercises of his pack

    Scenario: Nothing bought
      When Carla looks at her purchases
      Then she is led to the shop

  Rule: What cannot be read does not hide the rest

    Scenario: The packs cannot be read
      Given the packs of exercises cannot be read
      When Hugo looks at his purchases
      Then he can open his video course
      And he is told that his packs of exercises are missing
      When they can be read again, and he tries again
      Then he reads the exercises of his pack

    Scenario: The videos and files cannot be read
      Given the payments cannot be read
      When Hugo looks at his purchases
      Then he reads the exercises of his pack
      And he is told that his videos and files are missing

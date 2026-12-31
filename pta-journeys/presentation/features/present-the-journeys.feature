Feature: The journeys, as a presentation
  For whoever wonders what the platform does: stories, on the real screens, made by the tests themselves.

  Rule: It tells the stories

    Scenario: One slide per sentence
      Given a story of three sentences, played to its end
      When the presentation is made
      Then it has a cover, the story's title page, three slides and an end page
      And each slide has its sentence, its picture, who acts and where

    Scenario: Several moments in one sentence
      Given a sentence during which three pictures were taken
      When the presentation is made
      Then its slide shows them one after the other

    Scenario: An e-mail
      Given someone in the story reads an e-mail
      When the presentation is made
      Then its slide shows the e-mail as they read it

    Scenario: A new story
      Given a scenario is added to the journeys
      When the presentation is made
      Then it is in the presentation, with nothing else to write

  Rule: It can be shown to anybody

    Background:
      Given a presentation of a story

    Scenario: Without the Internet
      When the file is opened on a computer that is offline
      Then every picture is there, and nothing was asked from the Internet

    Scenario: From one slide to the next
      When the presenter presses the right arrow
      Then the next slide is shown, and its address can be shared

    Scenario: On a phone
      When it is opened on a phone
      Then the sentence and its picture fit the screen, and a swipe goes on

    Scenario: On paper
      When it is printed
      Then each slide has its page

    Scenario: With a keyboard and a screen reader
      When it is opened
      Then each picture is described by its sentence, and everything is reached with the keyboard

  Rule: It can be put on a website

    Scenario: Many small files instead of one large
      Given two stories, played to their end
      When the presentation is made as a site
      Then it has a page, its style and its script, and a folder of pictures for each story
      And its page is small

    Scenario: From a folder of a web server
      Given a presentation of a story, as a site
      When it is opened in a folder of a web server
      Then it shows the same slides as the single file
      And a picture is fetched only when it is about to be shown

  Rule: It never shows what does not work

    Scenario: A journey failed
      Given a presentation made the night before
      And one of the stories did not reach its end
      When the presentation is made
      Then no presentation is made, neither as a file nor as a site, and the one before is not kept in its place

    Scenario: The payment is simulated
      Given a picture of the payment page
      When the presentation is made
      Then it says that the payment is simulated

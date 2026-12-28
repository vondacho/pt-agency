Feature: Digital products

  Scenario: Files and videos, in order
    Given a digital product
    When Lucia adds a PDF, then a link to a video
    Then it holds the PDF, then the video

  Scenario: A file is not what it claims
    When Lucia adds a web page named "plan.pdf"
    Then it is refused

  Scenario: A file is too large
    When Lucia adds a video of more than 25 MB
    Then it is refused

  Scenario: Something is taken off
    Given a digital product holding a PDF and a video
    When Lucia takes the PDF off
    Then it holds the video only
    And the PDF can no longer be opened

  Scenario: Two videos are added at the same time
    Given a digital product
    When Lucia and her assistant each add a video at the same time
    Then it holds both videos

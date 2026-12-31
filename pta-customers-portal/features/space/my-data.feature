@closing
Feature: My data

  A client may take away everything a business holds about them: a page to read, and the same for another service. Alice has
  a pass, sessions, a programme and a training profile; Hugo bought a video course. Fabien wrote a note about Alice, and her
  coach another.

  Rule: I get everything the business holds about me

    Scenario: Alice downloads her data
      When Alice downloads her data
      Then she finds who she is, and her Unlimited pass
      And she finds the sessions she took part in, and those to come
      And she finds every version of her health answers, and her programme
      And the data file says the same as the page

    Scenario: What was bought
      When Hugo downloads his data
      Then he finds his video course, what he paid for it, and when

    Scenario: In the language of the site
      Given Alice reads the site in French
      When Alice downloads her data
      Then the page is in French

  Rule: What others wrote about me is said, not shown

    Scenario: The notes of the business and of the coaches
      When Alice downloads her data
      Then she reads that both have notes about her, and how to ask for them
      And neither file holds a word of these notes

    Scenario: Nobody wrote anything
      When Hugo downloads his data
      Then he reads nothing about notes

  Rule: Everything, or nothing

    Scenario: The training profile cannot be read
      Given the training profiles cannot be read
      When Alice asks for her data
      Then she gets no file, and is told to try again later

  Rule: Leaving takes nothing away from me

    Scenario: Before closing
      When Alice wants to close her account
      Then she is offered her data first, health answers included

    Scenario: Once closed
      Given Alice closed her account
      When Alice downloads her data from the closed account
      Then she finds who she is, and her Unlimited pass

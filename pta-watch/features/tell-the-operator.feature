Feature: The operator is told when something fails

  Rule: What is watched

    Scenario Outline: Something is wrong
      When <what> for <how long>
      Then the operator gets an e-mail and a notification saying so, and what to do

      Examples:
        | what                                       | how long                  |
        | a service or a portal is not ready         | 5 minutes                 |
        | a service keeps restarting                 | 3 restarts within an hour |
        | events wait, or cannot be applied          | 30 minutes                |
        | pta-booking cannot send its events         | 10 minutes                |
        | a payment to be given back is not          | 1 day                     |
        | the mailbox refuses the platform's sign-in | 30 minutes                |

    Scenario: Not before
      When a service or a portal is not ready for 4 minutes
      Then nobody is told

    Scenario Outline: What cannot be looked at counts as wrong
      When <what> does not answer the watcher for 5 minutes
      Then the operator gets an e-mail and a notification saying so, and what to do

      Examples:
        | what         |
        | the cluster  |
        | NATS         |
        | the database |

    Scenario: A deployment
      When a new version replaces the former one without interruption
      Then nobody is told

  Rule: Enough, not too much

    Scenario: It lasts
      Given the operator was told that pta-invoicing is not ready
      When it still is not
      Then they are told again once a day, not every minute

    Scenario: It is over
      Given the operator was told that pta-invoicing is not ready
      When it is ready again
      Then they are told that it is over, and how long it lasted

    Scenario: What cannot be looked at is not over
      Given the operator was told that pta-invoicing is not ready
      When the cluster does not answer the watcher for 5 minutes
      Then nobody is told that it is over

    Scenario: Everything at once
      When every service and portal is not ready for 5 minutes
      Then the operator gets one notification, which names them all

    Scenario: The mailbox is what fails
      Given e-mails cannot leave
      When a service or a portal is not ready for 5 minutes
      Then the notification reaches the phone all the same
      And the e-mail comes once the mailbox works again

    Scenario: Nobody's data
      When everything is wrong for 2 days
      Then an alert never holds a client's name, address or booking

  Rule: Silence is not proof

    Scenario: The whole cluster is down
      When the sites do not answer from the outside
      Then the operator's phone rings, although the cluster can say nothing
      And it rings once, not at every check
      And they are told when the sites answer again

    Scenario: A site stumbles for a moment
      When a site does not answer once, then does
      Then nobody is told

    Scenario: Nobody can be told
      Given neither e-mails nor notifications can leave
      When a service or a portal is not ready for 20 minutes
      Then the check from the outside fails, and says so

    Scenario: The watcher itself stops
      When it has not looked for 10 minutes
      Then the check from the outside fails, and says so

    Scenario: A certificate is about to end
      When one of the addresses' certificates ends in less than 14 days
      Then the operator is told

    Scenario: All is well
      When a week has passed
      Then the operator gets one e-mail: since when it watched, and what was wrong meanwhile

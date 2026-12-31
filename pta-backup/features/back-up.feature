Feature: The platform's data is backed up

  Everything the platform knows is in two databases: the services' (bookings, passes, payments, files) and the accounts'.
  They are saved every six hours in a store outside the cluster.

  Rule: A backup counts once it was restored

    Scenario: A backup
      When it is time for a backup
      Then the services' database and the accounts' are both in the store
      And each was restored into an empty database first, with all its rows

    Scenario: A backup that cannot be restored
      Given a backup was made
      And what is read of the databases is damaged from now on
      When it is time for a backup
      Then the backup counts as failed
      And the earlier backup is still there, alone

    Scenario: The store refuses
      Given the store no longer lets the cluster in
      When it is time for a backup
      Then the backup counts as failed

    Scenario: One of the two databases does not answer
      Given the accounts' database does not answer
      When it is time for a backup
      Then the backup counts as failed
      But the services' database is in the store

  Rule: Only the owner of the key reads them

    Scenario: Someone gets into the store
      Given a backup was made
      When it is opened without the owner's key
      Then nothing of it can be read

    Scenario: Someone gets into the cluster
      Given a backup was made
      When it is replaced and deleted with the cluster's own access to the store
      Then the store keeps the first one, whatever is asked
      And the owner still finds and reads it

  Rule: Kept for thirty days, no longer

    Everything of the last seven days, then the first backup of each day.

    Scenario Outline: What becomes of a backup
      Given a backup made <age> days ago, the <which> of its day
      When it is time for a backup
      Then it is <afterwards>

      Examples:
        | age | which  | afterwards |
        | 6   | second | kept       |
        | 8   | second | gone       |
        | 8   | first  | kept       |
        | 29  | first  | kept       |
        | 31  | first  | gone       |

    Scenario: Nothing is thrown away by a backup that failed
      Given a backup made 31 days ago, the first of its day
      And what is read of the databases is damaged from now on
      When it is time for a backup
      Then it is kept

  Rule: It brings the platform back

    Scenario: The databases are lost
      Given Alice has an account, and has booked Monday's class
      And a backup was made
      And both databases are lost
      When the owner restores the last backup with their key
      Then Alice's booking and her account are there

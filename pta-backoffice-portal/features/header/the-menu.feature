Feature: The menu
  On every page, the business's name, the menu, and the person's own controls.

  Rule: It is seen whole, on a computer as on a phone

    Scenario Outline: The owner's menu, which is the longest, in <language>
      Given Fabien reads the back office in <language>
      When he looks at the menu
      Then he sees his 9 pages, from "<first>" to "<last>"
      And nothing in the header is cut, and nothing covers anything else

      Examples:
        | language | first    | last   |
        | English  | Articles | Brand  |
        | German   | Artikel  | Marke  |
        | French   | Articles | Marque |

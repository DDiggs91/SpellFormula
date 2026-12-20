# Law 1: Conservation

```gherkin
Scenario: Mana is conserved while a pattern runs
  Given a battery holding 100 processed mana
  And a pattern that produces light, connected to the battery
  When the pattern runs for 10 seconds
  Then the processed mana left in the battery plus the raw mana returned to the environment equals 100

Scenario: Longer runs use more mana
  Given two identical patterns that produce light, on identical batteries
  When the first runs for longer than the second
  Then the first has used more mana
```

# Pattern: produces light

```gherkin
Scenario: A light pattern produces light
  Given a battery holding 100 processed mana
  And a pattern that produces light, connected to the battery
  When the pattern runs for 10 seconds
  Then the output is light of brightness B
  And X processed mana is used
  And X raw mana is returned to the environment
  And the pattern has worn by W
```

## Placeholders

| Placeholder | Meaning |
|---|---|
| B | Brightness of the light produced |
| X | Mana used in 10 seconds, and returned as raw mana (Law 1) |
| W | Wear on the pattern after 10 seconds (Law 4) |

# Law 3: Potential

```gherkin
Scenario: A battery leaks when nothing is using it
  Given a full battery connected to nothing
  When 1 day passes
  Then the battery has lost L processed mana
  And L raw mana has been returned to the environment

Scenario: A slow-leaking battery has a cost
  Given a standard battery and a slow-leak battery of the same size
  Then the slow-leak battery leaks less than the standard battery
  And it has either a lower output rate or a smaller storage capacity

Scenario: Battery output is capped
  Given a pattern that needs more mana per second than its battery can supply
  When the pattern runs
  Then it receives no more mana per second than the battery's output rate
```

## Placeholders

| Placeholder | Meaning |
|---|---|
| L | Processed mana a full, unused battery loses in 1 day |

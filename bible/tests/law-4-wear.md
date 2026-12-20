# Law 4: Wear

```gherkin
Scenario: An unpowered pattern does not wear
  Given a pattern that produces light, with no battery
  When 1 hour passes
  Then the pattern's wear has not changed

Scenario: A pattern on an empty battery does nothing
  Given a pattern that produces light, connected to an empty battery
  When 1 hour passes
  Then no light is produced
  And the pattern's wear has not changed

Scenario: More mana causes more wear
  Given two identical patterns that produce light
  When the first passes more mana than the second
  Then the first has worn more than the second

Scenario: A worn-out pattern stops
  Given a pattern that produces light
  When it runs for T hours
  Then the pattern is fully worn
  And it produces no more light

Scenario: A pattern stops when its battery runs dry
  Given a pattern that produces light, connected to a small battery
  When the battery empties while the pattern is running
  Then the light stops
  And the pattern stops wearing

Scenario: A worn-out pattern stops drawing mana
  Given a fully worn pattern, still connected to a battery
  When 1 hour passes
  Then the battery has lost only its normal leak

Scenario: Correction extends life at a cost
  Given a pattern that produces light
  And the same pattern with correction added
  When each runs until it is worn out, from a battery that does not run out first
  Then the corrected pattern runs for longer
  And the corrected pattern uses more mana per hour
```

## Placeholders

| Placeholder | Meaning |
|---|---|
| T | Hours a pattern that produces light runs before it is fully worn |

# Resonance

In the diagrams, `—` is a connecting line between glyphs and `———————` is a longer one, meaning the glyphs are further apart.

```gherkin
Scenario: A chain has one resonance
  Given a battery feeding υ — β — Η
  When the formula runs
  Then the formula's resonance is R

Scenario: Order changes the resonance
  Given a battery feeding β — υ — Η
  When the formula runs
  Then the formula's resonance is not R

Scenario: Spacing changes the resonance
  Given a battery feeding υ ——————— β — Η
  When the formula runs
  Then the formula's resonance is not R

Scenario: A louder glyph pulls harder
  Given a battery feeding υ — β — Η, with β made larger
  When the formula runs
  Then the formula's resonance is closer to C♯ than R is

Scenario: Adding glyphs tunes the resonance
  Given a formula whose resonance is between 440 and 466
  When υ glyphs are added to it
  Then its resonance moves toward 440
  And it uses more mana
```

## Placeholders

| Placeholder | Meaning |
|---|---|
| R | Resonance of υ — β — Η with standard spacing and size |

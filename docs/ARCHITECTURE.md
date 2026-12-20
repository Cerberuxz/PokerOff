# Architecture

## Engine (Stage 1, done)
- `Cards` - card ids 0..51 (`rank*4+suit`), parsing ("Jd", "10h").
- `HandEvaluator` - best 5 of 5-7 cards to a comparable Int score.
- `EquitySimulator` - Monte Carlo, seedable, cancellable by time budget.
- `DecisionEngine` - `GameState` -> `Advice` (action, equity, pot odds, raise size, reason).

## Recognition (Stage 2, planned)
Based on the sample screenshots, the table layout is fixed per resolution, so use fixed-ratio regions:
- Hero cards: bottom center, two overlapping cards (rank + suit pip). Template match rank glyphs and suit shapes (suits also separable by color: red = d/h, black = c/s).
- Board: center row, 0/3/4/5 cards.
- Pot: top-center label (`$80,000`). Bets: chip labels in front of each seat.
- Active opponents: seats with face-down cards and not dimmed / not tagged `FOLD`.
- Action buttons: bottom row. Middle button text is `CALL` or `CHECK`; its presence also signals it is the hero's turn.
- Calibrate templates from `docs/samples/` (8 screenshots + `ground_truth.json`, 2400x1080); keep regions configurable.
- Show advice only when the FOLD/CHECK|CALL/RAISE buttons are visible (hero to act). With CALL ANY pre-select buttons or no buttons, do nothing.
- Use OpenCV (or a lightweight alternative). No external AI API.

## Android (Stage 3, planned)
MediaProjection foreground service -> frame -> recognition -> engine (background thread) -> floating overlay (WindowManager).
Suggestion only: no taps, gestures, Accessibility control or ADB automation.

## Vision (Stage 2a, implemented)
`Frame` (ARGB) -> `TableReader.read` -> `TableState`. Cards are read by extracting the rank glyph and the small suit pip
in card-local coordinates (hero cards are tilted/scaled, constants in `TableReader`), normalising to 16x24 bitmaps and
matching against `templates.txt`. Below a similarity threshold the card is `null` (unknown), never a guess.
The Python reference in `tools/vis_ref.py` must stay in sync with `Glyphs.kt`.

# Development Status

**Stage 1 (engine):** done, tests pass on CI.
**Stage 2a (cards, turn, CALL/CHECK):** written; Python reference reads all samples correctly.
**Stage 2b (pot, bets, opponents, slider):** written; Python reference matches all 15 samples (pot 15/15, bets 15/15,
active seats 15/15, slider 15/15). The Kotlin port of 2a and 2b has NOT been compiled yet: run CI first and fix errors.

## How numbers are read
White-on-dark text boxes at fixed positions -> split into glyphs -> 16x24 bitmaps -> nearest template (`digits.txt`).
`174.9K`-style values use a baseline dot; `,` hangs below the baseline and is ignored.
Total pot for the engine = pot label + all bets in front of players; toCall = highest bet - your bet.

## Known gaps / caveats
- Digit `6` has never been seen: its template is DERIVED from a 9 rotated 180 degrees. Send a screenshot with a 6 in a pot/bet/slider
  value and add it to `tools/build_digits.py` TEXTS.
- Bet pill positions known for 5 of 6 seats (TR, L, R, BL, hero). The top-left seat's pill has never been seen.
- Readings are validated on the same screenshots the templates were built from (cross-font test: 41/41 small-text digits matched
  from the large slider font). Expect a few misses on unseen amounts until more samples are added.
- The open raise slider hides the right-hand seat (its bet and whether it is still in): those come back as unknown and
  `Advisor` returns null. Advise from the frame where your buttons first appear, before the slider opens.
- Opponent seats are "active" when their yellow stack label is lit; folded and empty seats look the same (both inactive).
- Calibrated on 2400x1080 only.

## Next
1. Run CI, fix compile/test issues.
2. Stage 3: Android app (MediaProjection capture, overlay) wiring `TableReader` -> `Advisor` -> `DecisionEngine`.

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
- Digits and the K / M suffixes have all been seen at least once; 5 and 6 only a few times.: its template is DERIVED from a 9 rotated 180 degrees. Send a screenshot with a 6 in a pot/bet/slider
  value and add it to `tools/build_digits.py` TEXTS.
- Bet pill positions are mapped for all 6 seats (TL, TR, L, R, BL, hero); TL, R and BL are each based on 1-3 samples.
- Readings are validated on the same screenshots the templates were built from (cross-font test: 41/41 small-text digits matched
  from the large slider font). Expect a few misses on unseen amounts until more samples are added.
- The open raise slider hides the right-hand seat (its bet and whether it is still in): those come back as unknown and
  `Advisor` returns null. Advise from the frame where your buttons first appear, before the slider opens.
- Opponent seats are "active" when their yellow stack label is lit; folded and empty seats look the same (both inactive).
- Calibrated on 2400x1080 only.

## Stage 3 (Android app): written, never compiled or run on a device
- `app/`: `MainActivity` (permissions + start/stop), `CaptureService` (MediaProjection -> ImageReader -> `Frame` ~1 fps ->
  `TableReader` -> `AdvicePresenter` -> overlay). Overlay is non-touchable and sits bottom-left, outside the areas the reader uses.
- Plain Android APIs only (no AndroidX), AGP 8.5.2, compileSdk 34, minSdk 26.
- Untested on a real device: capture size/rotation handling, overlay position, performance of the pixel copy (~2.6M pixels/frame).

## First phone test (user feedback) and fixes
- "Can't read your cards" on pairs in hand (4-4, 10-10): the game draws a cyan glow around the cards; the glow was counted as ink.
  Ink now requires blue < 150 as well (black and red glyphs pass, cyan does not).
- "Can't read a bet / the pot" when the amount contained a 6: the 6 template was a guess. Real 6s are now in the templates.
- Wrong pot odds: the top-left seat's bet pill was not mapped (now it is).
- "equity 0%" on the 6-8 river hand was correct (the pair of 4s is on the board, so almost any opponent card beats the kicker).
- Second phone report ("Can't read a bet" on 90,000): the small-font 9 had never been seen. Digit matching now also
  tolerates font-size differences (min similarity 0.72) but rejects near-ties (margin 0.05); a real small 9 was added.
- Reader now matches all 25 samples (cards 99/99, digits 95/95, pot/bets/active seats 24/24 in the Python reference).

## Engine v2: faster and more accurate (all statistics, no hand-tuned guesses added)
- Hand evaluator is allocation-free (bit masks). Verified identical to the old one on 400,000 random hands.
- Monte Carlo stops as soon as the decision is statistically clear (equity > 3 standard errors from every decision line).
  Measured on 70 random spots: same action as a 12,000-sample reference in 70/70, using about 2,500 samples on average
  instead of a fixed 20,000 (roughly 8x less work), and still spending up to 30,000 on close calls.
- Exact enumeration (no sampling error) when exactly one opponent is left on the flop/turn/river; checked against 60k-sample Monte Carlo.
- Advice now carries standard error, sample count, EV in chips (equity*pot - (1-equity)*toCall) and a "close call" flag.
- Screen capture: the app first probes three button pixels and skips the full-frame read while it is not your turn;
  frame conversion uses bulk int reads instead of per-byte reads.
- Remaining model limit: opponents are assumed to hold random hands. That ignores what their bets say about their hands.
  Fixing it needs real data on how these bots play (e.g. record showdown hands against their actions).

## Phone reports so far
- "Can't read a bet" on 56,400: the small-font 5 had never been seen (a 5 and a 6 look alike). Added; samples now 26.

## CI notes
- The first CI run failed in `android-actions/setup-android` (it tried to install a package named `tools`). The workflow now just accepts
  the licenses of the SDK preinstalled on GitHub's runners.
- The raise slider's value bubble can cover a seat's stack label (seen at 1.4M), so seat activity is unreliable while it is open.

## Next
1. Run CI (builds tests + APK). Fix compile errors.
2. Install the APK, try on a live table, report what the overlay says versus the screen (misreads, lag, wrong advice).
3. Collect more screenshots (digit 6, top-left seat bets, other table themes) and re-run the template builders.

## v0.2 auto-play (written, NOT compiled or run yet)
- Slider geometry measured from the samples: the knob (x = 2051) moves linearly with the amount; bottom = minimum raise, top = all-in. The value shown at the top of the open slider (box 1960,112-2135,172) read correctly on 7/7 samples in the Python reference; the yellow hero-stack label (box 1145,921-1285,966) reads after a yellow->white conversion.
- Button centres (2400x1080): FOLD 1395,1023 - CALL/CHECK 1742,1023 - RAISE/CONFIRM 2090,1023; *All In* preset 2215,290.
- Unknown until a phone test: whether the *All In* preset needs CONFIRM only (assumed), whether drags starting on the knob are accepted at 450 ms, and the button layout when raising is impossible (opponent all-in): then the RAISE button is dim, `heroTurn` is false, and the game's timer folds.
- Stack readings are rounded by the game ("$990K"), so profit is approximate; blinds rise during a game.

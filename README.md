# Poker Advisor

Assistant for **offline / play-money** Texas Hold'em mobile games (bots only).
It reads the table and tells you **Fold, Call/Check or Raise** using statistics (Monte Carlo equity vs. pot odds), never guesses, and - only if you switch **Auto-play** on - makes the move for you.

## Status

| Stage | Scope | State |
|-------|-------|-------|
| 1 | Pure Kotlin engine: hand evaluator, equity simulator, decision logic, tests | Done (this repo) |
| 2a | Screen reader: hero + board cards, your-turn detection, CALL/CHECK label | Done (needs CI run) |
| 2b | Pot, bets, active opponents, raise-slider detection, `Advisor` (table -> engine input) | Done (needs CI run) |
| 3 | Android app: MediaProjection capture + floating overlay (`app/`) | Written (needs CI run + device test) |

## How the advice is computed

- **Equity**: win chance (ties split) vs. N random opponent hands. Exact enumeration for one opponent after the flop; otherwise
  Monte Carlo that stops once the decision is statistically clear (3 standard errors), capped at 30k deals and a time budget.
- **Pot odds**: `toCall / (pot + toCall)`, the break-even equity for a call.
- **Rule**:
  - `RAISE` if equity >= max(fair share + 0.15, pot odds + 0.15), sized 50 / 75 / 100% of pot by strength
  - else `CHECK` if free
  - else `CALL` if equity >= pot odds + 0.02
  - else `FOLD`
- **EV** shown in chips: `equity*pot - (1-equity)*toCall`; "close call" is flagged when equity is within 1.5 standard errors of a line.
- All thresholds live in `DecisionConfig`.

## Limits

Opponents' cards are hidden, so equity assumes random hands. This is the best odds-based play, not a guaranteed win. It does not model opponent behavior or position yet.

## Run

```bash
gradle wrapper          # once, generates ./gradlew
./gradlew test
./gradlew :engine:run --args="Jd 3d | 7d 5s 2s Jh | 3 | 80000 | 20000"
```
Format: `hero | board | opponents | pot | toCall` (board blank for preflop).

## Layout

```
engine/   pure Kotlin/JVM poker maths, no Android dependencies
vision/   screen reader (pure Kotlin) + glyph templates
tools/    Python reference + build_templates.py
docs/     architecture + development status
```

## Install the app (from your phone)

1. Push to GitHub; open the **Actions** tab -> latest run -> **Artifacts** -> `poker-advisor-debug-apk` (a zip containing `app-debug.apk`).
2. Unzip, install the APK (allow "install unknown apps" for your browser/file manager).
3. Open **Poker Advisor** -> **Start** -> allow *Display over other apps*, then the screen-capture prompt.
4. Switch to the poker game in landscape. A small box at the bottom-left shows `RAISE ~52,000`, `CALL 10,000`, `CHECK` or `FOLD`
   with equity and the break-even percentage. It never taps for you.
5. Stop from the notification or the app.

The box says "Can't read ..." when a card or amount could not be read; decide yourself then.
The advice is computed when your buttons first appear. While the raise slider is open the box keeps the last advice.

## Auto-play (v0.2)

For testing the strategy against offline bots. Never use it on real-money or online tables with real players.

1. Install the new APK, open the app, tap the **Auto-play** switch: it opens Android Accessibility settings. Turn on **Poker Advisor auto-play** (this is what allows taps and the slider drag).
2. Tap **Start**, switch to the game. A round **AUTO ON/OFF** button sits at the bottom-right; tap it to pause or resume without leaving the game.
3. On your turn it waits until the table is steady (two identical frames), pauses a random 0.5-1.2 s, then taps FOLD / CALL / CHECK, or for a raise: opens the slider, taps *All In* once to learn the slider's maximum, drags the knob to the target, corrects from the number the game shows, and taps CONFIRM. Raises above 85% of the maximum become all-in.
4. It does nothing when it cannot read the table ("Can't read ..."): the game's own timer will fold for you.
5. Every auto move is appended to `autoplay_log.csv` (app files folder: `Android/data/poker.advisor.app/files`) with cards, pot, action, equity and stack; the overlay and start screen show hands played, chips won/lost and VPIP.

Reading the results: chip profit over a few dozen hands is mostly luck. Judge after several hundred hands, and remember blinds rise during a game, so compare profit per blind level, not raw chips.

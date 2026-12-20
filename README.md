# Poker Advisor

Suggestion-only assistant for **offline / play-money** Texas Hold'em mobile games.
It reads the table and tells you **Fold, Call/Check or Raise** using statistics (Monte Carlo equity vs. pot odds), never guesses, and never taps for you.

## Status

| Stage | Scope | State |
|-------|-------|-------|
| 1 | Pure Kotlin engine: hand evaluator, equity simulator, decision logic, tests | Done (this repo) |
| 2 | Screen recognition: cards, pot, bets, active players, action buttons | Planned |
| 3 | Android app: MediaProjection capture + floating overlay | Planned |

## How the advice is computed

- **Equity**: win chance (ties split) vs. N random opponent hands, ~20k simulated deals, time-budgeted.
- **Pot odds**: `toCall / (pot + toCall)`, the break-even equity for a call.
- **Rule**:
  - `RAISE` if equity >= max(fair share + 0.15, pot odds + 0.15), sized 50 / 75 / 100% of pot by strength
  - else `CHECK` if free
  - else `CALL` if equity >= pot odds + 0.02
  - else `FOLD`
- All thresholds live in `DecisionConfig`.

## Limits

Opponents' cards are hidden, so equity assumes random hands. This is the best odds-based play, not a guaranteed win. It does not model opponent behavior or position yet.

## Run

```bash
gradle wrapper          # once, generates ./gradlew
./gradlew :engine:test
./gradlew :engine:run --args="Jd 3d | 7d 5s 2s Jh | 3 | 80000 | 20000"
```
Format: `hero | board | opponents | pot | toCall` (board blank for preflop).

## Layout

```
engine/   pure Kotlin/JVM, no Android dependencies
docs/     architecture + development status
```

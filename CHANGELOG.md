# Changelog

## [Unreleased]
### Fixed
- "Can't read a bet" on `158K`: the chip icon's edge inside the bet box was taken for a decimal point (read as 0.158K) and the small-font `8` tied with `3`. A decimal point now needs digits on both sides, and small-font `1 5 8 K` templates were added. New sample `s28_small_font_158k.jpg` with tests.
### Added (v0.2: auto-play + new look)
- `AutoPlayService` (accessibility, gestures only): taps FOLD / CALL-CHECK / RAISE, drags and corrects the raise slider (`RaiseMath`, `TableReader.sliderValue/sliderKnobY`).
- Session stats (`SessionStats`): hands, chips won/lost, VPIP, drawdown; CSV log of every auto move; hero stack reader.
- New overlay (accent bar, AUTO badge, stats line), round on-screen AUTO toggle, redesigned start screen.
- Tests: `RaiseMathTest`, `SessionStatsTest`, `SliderReadTest` (slider value/knob/stack on the real samples).
### Added
- Stage 1 engine: 7-card hand evaluator, Monte Carlo equity simulator, pot-odds decision engine, CLI, unit tests.

### Added (Stage 2a)
- `vision` module: reads hero and board cards, detects your turn and CALL vs CHECK from a frame.
- `tools/build_templates.py`: rebuilds glyph templates from `docs/samples` + `ground_truth.json`.
- CI now runs all modules (`gradle test`).

### Added (Stage 2b)
- Pot and bet-pill reading (digit templates), active-opponent detection, raise-slider detection.
- `Advisor.toGameState`: turns a read table into the engine's `GameState` (null when anything is unknown).
- Samples 11-15 (raise slider) and digit template builder `tools/build_digits.py`.

### Added (Stage 3)
- `app` module: foreground screen-capture service (MediaProjection), non-touchable overlay, Start/Stop screen.
- `AdvicePresenter` (pure Kotlin, tested): turns a read table into the overlay text and caches by situation.
- CI builds the debug APK and uploads it as an artifact.

### Engine v2
- Allocation-free evaluator, sequential stopping, exact heads-up enumeration, EV and close-call flag, cheaper turn probe in the app.
- Sample 26 (56,400 bet) and a real small-font 5.

# Changelog

## [Unreleased]
### Added
- Stage 1 engine: 7-card hand evaluator, Monte Carlo equity simulator, pot-odds decision engine, CLI, unit tests.

### Added (Stage 2a)
- `vision` module: reads hero and board cards, detects your turn and CALL vs CHECK from a frame.
- `tools/build_templates.py`: rebuilds glyph templates from `docs/samples` + `ground_truth.json`.
- CI now runs all modules (`gradle test`).

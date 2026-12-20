# Development Status

**Current stage:** 1 complete (engine + tests written).
**Caveat:** Kotlin sources were written without a local Kotlin compiler; the algorithms were cross-checked with a Python port (evaluator categories, equities: AA vs 1 = 85%, 72o vs 1 = 35%). Run `./gradlew :engine:test` first and fix any compile errors.

## Next
1. Run tests locally, generate Gradle wrapper.
2. Stage 2: add `docs/samples/` screenshots, build region config + recognizers with tests against them.
3. Stage 3: Android module.

## Ideas (not started)
- Position awareness, opponent tendencies, draw/outs display, preflop range chart.

# Development Status

**Stage 1 (engine):** done, tests pass on CI.
**Stage 2a (vision):** written; validated with a Python reference (`tools/vis_ref.py`) on all 8 samples:
rank 35/35 and suit 35/35 leave-one-screenshot-out, plus turn/button detection 8/8.
The Kotlin port has NOT been compiled yet: run CI and fix any errors first.

## Known gaps
- Rank templates exist for 2 3 4 5 7 9 T J Q A. **6, 8 and K are unseen**: the reader returns null (unreadable)
  instead of guessing. Add screenshots containing them to `docs/samples/`, label them in `ground_truth.json`,
  run `python3 tools/build_templates.py`.
- Hero card position/tilt calibrated on one phone resolution (2400x1080, uniform scale for others).
- Pot, bet labels and opponent count are not read yet (Stage 2b: needs digit templates; only 0,1,2,7,8 seen).

## Next
1. Run CI, fix compile/test issues.
2. Collect screenshots with 6, 8, K and digits 3,4,5,6,9 in the pot / bet labels.
3. Stage 2b: pot + bets + active opponents. Then Stage 3 Android overlay.

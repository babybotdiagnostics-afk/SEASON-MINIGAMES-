# Season Minigames

An Android helper that plays Mafia City's season minigames for you. First game: **Treasure Breaker King**.

## Install

1. On your phone, open the **Releases** page of this repo → **latest** → download `Season-Minigames.apk` and install it.
2. Open the app → **1 Turn on the accessibility service** → Season Minigames → On.
   (If Android says it's restricted: Settings → Apps → Season Minigames → ⋮ → Allow restricted settings.)
3. Open the app again: the floating 💎 window pops up and Mafia City opens.

## Play Treasure Breaker King

1. Open Treasure Breaker King and enter **Challenge Mode** for a leaderboard run, or **Normal Mode** for rewards.
2. Tick **Fast forward Color Bomb animation** under the board (games go quicker).
3. Keep the floating window below the board, tap 💎 → **▶ START**.
4. The bot plays until the moves counter shows 0. Open **Settings & Scores** from the floating window to see your best score for each strategy and recent runs.

**⏩ AUTO FINISH** plays out whatever moves are left, a bit quicker (handy if you played some yourself). **WATCH** shows what it would tap without tapping. **1 TAP** does a single move. The red square stops it; holding the 💎 handle also stops it.

## How it decides

Each move it:

1. Waits until the gems stop falling (compares a few screenshots in a row).
2. Finds the board (the dark teal box) and every gem: red, yellow, green, blue, purple, Color Bombs (pale emblem in the middle) and the rainbow Universal Bomb.
3. Works out every chain you could tap. Same-colored gems link when they're within about 1.85 gem widths of each other, hop by hop. (Checked against the recording: the first tap there linked exactly 17 reds, then 8 blues, then 6 yellows.)
4. Estimates how many gems each chain and its bomb reactions will clear. A clear of 6 or more can create a Color Bomb, and a clear of 23 or more can create a Universal Bomb.
5. **Lookahead** (default) projects eight possible refills for each promising tap and estimates the best follow-up. It also checks whether tapping a different gem in the same group could position a new bomb closer to existing bombs. On the last move it uses the current board alone. **Bomb builder** favors saving lone bombs for later reactions. **Greedy** favors the current clear with a bonus for creating a bomb. Set the strategy before starting a run and compare scores in the same game mode.
6. Reads the moves counter above the board straight from the pixels (`CounterReader`, digit shapes taken from the recording; it read all 88 test frames right). A new value is only believed if it's one less right after a tap, or reads the same twice in a row.
7. Checks every tap against the counter: the counter drops the instant the game takes a tap. If the board settles and the counter hasn't moved, the tap didn't register, so it isn't counted and the bot taps again (a different gem if the same spot fails twice).
8. Keeps going until the counter shows 0. Only if the counter can't be read does it count its own taps, and even then it keeps going until taps stop doing anything.
9. Taps at a human pace: every wait is different, the speed drifts slowly between quicker and slower stretches, the odd longer look or few-second break, a little extra time after big combos, a different press length every tap with a pixel or two of finger wobble, and a different spot on the gem every time.

It never touches Support Bomb, Fixative, Dye or anything that costs gold.

## Move tracking

The tracker keeps the 300 most recent verified moves per strategy on the phone. Each row records
the raw prediction, actual score increase, chain size, predicted bombs used and created, and the
counter before the tap. Rows require a one-move decrease and two matching readings of the score
on a settled board. Settings & Scores shows the sample count and mean points for the selected
strategy. **Copy stats** copies its CSV to the clipboard. The created-bomb column uses 0 for
none, 1 for a Color Bomb, and 2 for a Universal Bomb.

**Learned values** starts off. Enable it before starting a new run to adjust the planner's
expected points for plain clears, single-bomb clears, and multiple-bomb clears based on the
strategy's own recent results. Adjustments start after eight samples in the relevant group and
are capped at 35% of the prediction or 12 points, whichever is smaller. Original and learned
runs have separate high scores. For a fair comparison, play repeated runs in the same game mode.

## Offline comparison

All three strategies started from the same recorded board and played 50 moves on each of 40 paired refill seeds. The benchmark uses staggered columns and seeded drops. The game engine's actual physics, score, and leaderboard were outside this test.

| Strategy | Average score | Lookahead wins against it |
| --- | ---: | ---: |
| Lookahead | 631.5 | |
| Bomb builder | 502.5 | 40 / 40 |
| Greedy | 501.9 | 39 / 40 |

Run the comparison from the repository root with JDK 17 or newer:

```bash
classes=$(mktemp -d)
main=app/src/main/java/com/seasonminigames/bot/core
tests=app/src/test/java/com/seasonminigames/bot/core
javac -d "$classes" "$main"/*.java "$tests"/TestImages.java "$tests"/StrategyBenchmark.java
java -cp "$classes:app/src/test/resources" com.seasonminigames.bot.core.StrategyBenchmark 40 19023
```

## Code

- `app/src/main/java/com/seasonminigames/bot/core/` contains the Android-independent game logic. `Planner` scores chains and bomb reactions. `Lookahead` projects refills and follow-up taps. `GemDetector`, `Settle`, `CounterReader`, and `TreasureBrain` identify and track the board.
- `MinigameService` — screenshots, reading the score, taps, floating window.
- `MainActivity` — app screen, settings and scores.
- Unit tests run on real screenshots from the recording (`app/src/test/resources`).

Every push builds the APK on GitHub Actions; pushes to `main` update the **latest** release.

Heads up: automating a game can be against its rules and could put the account at risk.

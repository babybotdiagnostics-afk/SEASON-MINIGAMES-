# Season Minigames

An Android helper that plays Mafia City's season minigames for you. First game: **Treasure Breaker King**.

## Install

1. On your phone, open the **Releases** page of this repo → **latest** → download `Season-Minigames.apk` and install it.
2. Open the app → **1 Turn on the accessibility service** → Season Minigames → On.
   (If Android says it's restricted: Settings → Apps → Season Minigames → ⋮ → Allow restricted settings.)
3. Open the app again: the floating 💎 window pops up and Mafia City opens.

## Play Treasure Breaker King

1. Open the Treasure Breaker King event and press **Normal Mode**.
2. Tick **Fast forward Color Bomb animation** under the board (games go quicker).
3. Keep the floating window below the board, tap 💎 → **▶ START**.
4. The bot plays until the moves run out, then shows the score. Scores are kept on the app screen.

**WATCH** shows what it would tap without tapping. **1 TAP** does a single move. The red square stops it; holding the 💎 handle also stops it.

## How it decides

Each move it:

1. Waits until the gems stop falling (compares a few screenshots in a row).
2. Finds the board (the dark teal box) and every gem: red, yellow, green, blue, purple, Color Bombs (pale emblem in the middle) and the rainbow Universal Bomb.
3. Works out every chain you could tap. Same-colored gems link when they're within about 1.85 gem widths of each other, hop by hop. (Checked against the recording: the first tap there linked exactly 17 reds, then 8 blues, then 6 yellows.)
4. Scores each chain: gems wiped out now, including any bombs it sets off and the bombs those reach, plus a bonus for leaving a new Color Bomb (6+) or Universal Bomb (24+).
5. **Bomb builder** (default) holds a single bomb back instead of spending it on its own, so bombs pile up and go off together for big combos. In the last few moves it spends everything. **Greedy** just takes the most points each tap. Switch on the app screen and compare scores.
6. Reads the moves counter above the board. If it can't, it counts its own taps (starting from the "Moves at the start" setting, 50 for Normal mode).
7. Taps a gem near the middle of the chain at a human pace. If a tap changed nothing, it doesn't count it and tries a different gem.

It never touches Support Bomb, Fixative, Dye or anything that costs gold.

## Code

- `app/src/main/java/com/seasonminigames/bot/core/` — everything that decides, with no Android code: `GemDetector` (board + gems), `Planner` (chains, bombs, scoring), `Settle` (have the gems stopped?), `TreasureBrain` (one game: moves, dud taps, game over), `Pace` (human timing).
- `MinigameService` — screenshots, reading the counter, taps, floating window.
- `MainActivity` — app screen, settings and scores.
- Unit tests run on real screenshots from the recording (`app/src/test/resources`).

Every push builds the APK on GitHub Actions; pushes to `main` update the **latest** release.

Heads up: automating a game can be against its rules and could put the account at risk.

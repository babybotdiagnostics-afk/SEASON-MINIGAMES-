package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Offline comparison. Starts from the recorded board and uses column gravity and seeded refills. */
public final class StrategyBenchmark {
    private static final int MOVES = 50;
    private static final int COLUMNS = 8;

    public static void main(String[] args) {
        int runs = args.length == 0 ? 24 : Integer.parseInt(args[0]);
        long firstSeed = args.length < 2 ? 2701 : Long.parseLong(args[1]);
        GemDetector.Result start = new GemDetector().detect(TestImages.load("start.jpg"), null);
        Planner.Strategy[] strategies = Planner.Strategy.values();
        int[][] scores = new int[strategies.length][runs];
        for (Planner.Strategy strategy : strategies) {
            long total = 0;
            for (int run = 0; run < runs; run++) {
                int score = play(start, strategy, firstSeed + run);
                scores[strategy.ordinal()][run] = score;
                total += score;
            }
            System.out.printf("%s: %.1f pts average across %d runs%n", strategy.label, total / (double) runs, runs);
        }
        int[] lookahead = scores[Planner.Strategy.LOOKAHEAD.ordinal()];
        for (Planner.Strategy baseline : List.of(Planner.Strategy.BOMB_BUILDER, Planner.Strategy.GREEDY)) {
            int wins = 0, draws = 0;
            for (int run = 0; run < runs; run++) {
                int difference = lookahead[run] - scores[baseline.ordinal()][run];
                if (difference > 0) wins++;
                if (difference == 0) draws++;
            }
            System.out.printf("Lookahead versus %s: %d wins, %d draws, %d losses%n",
                baseline.label, wins, draws, runs - wins - draws);
        }
    }

    private static int play(GemDetector.Result start, Planner.Strategy strategy, long seed) {
        Planner.Settings settings = new Planner.Settings();
        strategy.apply(settings);
        Planner planner = new Planner(settings);
        List<Gem> gems = start.gems;
        int score = 0;
        Random sequence = new Random(seed);
        for (int left = MOVES; left > 0; left--) {
            Planner.Move move = planner.choose(gems, start.gemSize, left, null, start.board);
            if (move == null) break;
            score += move.points;
            gems = refill(gems, move, start.board, start.gemSize, new Random(sequence.nextLong()));
        }
        return score;
    }

    private static List<Gem> refill(List<Gem> gems, Planner.Move move, Box box, double size, Random random) {
        List<List<Gem>> columns = new ArrayList<>();
        for (int col = 0; col < COLUMNS; col++) columns.add(new ArrayList<>());
        double width = box.width() / (double) COLUMNS;
        for (Gem gem : gems) {
            if (!move.cleared.contains(gem)) column(columns, box, width, gem).add(gem);
        }
        if (move.createdBomb != null) {
            Gem bomb = new Gem(move.tap.x, move.tap.y, move.createdBomb, true);
            column(columns, box, width, bomb).add(bomb);
        }
        for (List<Gem> column : columns) column.sort(Comparator.comparingInt((Gem g) -> g.y).reversed());
        int remaining = gems.size() - columns.stream().mapToInt(List::size).sum();
        for (int i = 0; i < remaining; i++) {
            List<Gem> first = columns.get(random.nextInt(COLUMNS));
            List<Gem> second = columns.get(random.nextInt(COLUMNS));
            List<Gem> column = first.size() <= second.size() ? first : second;
            column.add(new Gem(0, 0, Gem.Color.PLAIN[random.nextInt(Gem.Color.PLAIN.length)], false));
        }
        List<Gem> board = new ArrayList<>();
        for (int col = 0; col < COLUMNS; col++) {
            double y = box.bottom - size * 0.45;
            for (Gem gem : columns.get(col)) {
                double x = box.left + (col + 0.5 + (random.nextDouble() - 0.5) * 0.31) * width;
                board.add(new Gem((int) x, (int) y, gem.color, gem.bomb));
                y -= size * (0.84 + random.nextDouble() * 0.23);
            }
        }
        return board;
    }

    private static List<Gem> column(List<List<Gem>> columns, Box box, double width, Gem gem) {
        int i = (int) ((gem.x - box.left) / width);
        return columns.get(Math.max(0, Math.min(COLUMNS - 1, i)));
    }
}

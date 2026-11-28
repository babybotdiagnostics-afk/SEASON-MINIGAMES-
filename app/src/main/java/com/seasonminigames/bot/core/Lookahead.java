package com.seasonminigames.bot.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Ranks the current tap by its clear and the best follow-up across several plausible refills. */
final class Lookahead {
    private static final int SHORTLIST = 10;
    private static final int REFILLS = 8;
    private static final double NEXT_MOVE_WEIGHT = 0.72;

    private final Planner planner;
    private final Planner.Settings settings;

    Lookahead(Planner planner, Planner.Settings settings) {
        this.planner = planner;
        this.settings = settings;
    }

    Planner.Move choose(List<Gem> gems, double size, int moves, List<int[]> avoid, Box board,
                        List<Planner.Move> candidates) {
        candidates.sort(Comparator.comparingDouble((Planner.Move m) -> m.value).reversed());
        // Use the same hypothetical refill streams for each candidate so draws don't favor one tap.
        long[] seeds = new long[REFILLS];
        Random rng = new Random(seedFor(gems, size, board));
        for (int i = 0; i < seeds.length; i++) seeds[i] = rng.nextLong();
        Planner.Move best = null;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < Math.min(SHORTLIST, candidates.size()); i++) {
            Planner.Move move = candidates.get(i);
            double value = rank(gems, size, moves, board, move, seeds);
            Gem alternate = alternateTarget(gems, move, size, avoid);
            if (alternate != null) {
                Planner.Move shifted = move.at(alternate);
                double shiftedValue = rank(gems, size, moves, board, shifted, seeds);
                // Keep the central, unambiguous target when projected scores are close.
                if (shiftedValue > value + 1.0) {
                    value = shiftedValue;
                    move = shifted;
                }
            }
            if (value > bestValue || (value == bestValue && Planner.better(move, best))) {
                best = move;
                bestValue = value;
            }
        }
        return best;
    }

    private double rank(List<Gem> gems, double size, int moves, Box board, Planner.Move move,
                        long[] seeds) {
        double sum = 0;
        double worst = Double.POSITIVE_INFINITY;
        for (long seed : seeds) {
            List<Gem> settled = project(gems, size, board, move, new Random(seed));
            int bombs = 0;
            for (Gem gem : settled) if (gem.bomb) bombs++;
            double bestNext = 0;
            for (Planner.Move reply : planner.candidates(settled, size, moves > 0 ? moves - 1 : -1, null)) {
                // Price a future bomb only when there is a turn available to use it.
                double value = planner.expectedPoints(reply.points, reply.bombsUsed);
                if (moves != 2 && reply.createdBomb != null) {
                    double bombValue = reply.createdBomb == Gem.Color.UNIVERSAL
                        ? settings.universalBombValue : settings.colorBombValue;
                    value += 0.55 * bombValue;
                }
                if (moves != 2) value += 0.8 * (bombs - reply.bombsUsed);
                bestNext = Math.max(value, bestNext);
            }
            sum += bestNext;
            worst = Math.min(worst, bestNext);
        }
        // Favor plays with a useful follow-up even when the new colors break the wrong way.
        double forecast = 0.85 * sum / seeds.length + 0.15 * worst;
        return planner.expectedPoints(move.points, move.bombsUsed) + NEXT_MOVE_WEIGHT * forecast;
    }

    private static Gem alternateTarget(List<Gem> gems, Planner.Move move, double size, List<int[]> avoid) {
        if (move.createdBomb == null) return null;
        Gem best = null;
        double value = Double.NEGATIVE_INFINITY;
        for (Gem gem : move.chain) {
            if (gem.bomb || gem.dist(move.tap) < size || Planner.blocked(gem, size, avoid)) continue;
            double proximity = 0;
            for (Gem other : gems) {
                if (other.bomb && !move.cleared.contains(other)) {
                    proximity += Math.max(0, 4.0 - gem.dist(other) / size);
                }
            }
            double rank = proximity + 0.22 * (gem.y - move.tap.y) / size;
            if (rank > value) {
                value = rank;
                best = gem;
            }
        }
        return best;
    }

    static List<Gem> project(List<Gem> gems, double size, Box board, Planner.Move move, Random random) {
        List<Gem> retained = new ArrayList<>(gems.size());
        int floor = board.bottom - (int) Math.round(size * 0.42);
        for (Gem gem : gems) {
            if (!move.cleared.contains(gem)) retained.add(gem);
        }
        if (move.createdBomb != null) retained.add(new Gem(move.tap.x, move.tap.y, move.createdBomb, true));
        retained.sort(Comparator.comparingInt((Gem gem) -> gem.y).reversed().thenComparingInt(gem -> gem.x));
        List<Gem> settled = new ArrayList<>(gems.size());
        double diameter = size * (0.88 + random.nextDouble() * 0.14);
        int margin = Math.max(1, (int) Math.round(diameter / 2));
        int left = board.left + margin;
        int right = Math.max(left, board.right - margin - 1);
        int top = board.top + margin;
        for (Gem gem : retained) {
            int bestX = Math.max(left, Math.min(right, gem.x));
            int bestY = landing(settled, bestX, floor, diameter);
            for (int direction = -1; direction <= 1; direction += 2) {
                int x = Math.max(left, Math.min(right, gem.x + direction * (int) (diameter * 0.29)));
                int y = landing(settled, x, floor, diameter);
                if (y > bestY + size * 0.12) {
                    bestY = y;
                    bestX = x;
                }
            }
            settled.add(new Gem(bestX, Math.max(top, bestY), gem.color, gem.bomb));
        }
        while (settled.size() < gems.size()) {
            int bestX = left, bestY = Integer.MIN_VALUE;
            for (int i = 0; i < 6; i++) {
                int x = left + random.nextInt(right - left + 1);
                int y = landing(settled, x, floor, diameter);
                if (y > bestY) {
                    bestY = y;
                    bestX = x;
                }
            }
            if (bestY < top) break;
            Gem.Color color = Gem.Color.PLAIN[random.nextInt(Gem.Color.PLAIN.length)];
            settled.add(new Gem(bestX, bestY, color, false));
        }
        return settled;
    }

    private static int landing(List<Gem> settled, int x, int floor, double diameter) {
        int y = floor;
        for (Gem gem : settled) {
            double dx = Math.abs(x - gem.x);
            if (dx < diameter) {
                y = Math.min(y, gem.y - (int) Math.ceil(Math.sqrt(diameter * diameter - dx * dx)));
            }
        }
        return y;
    }

    private static long seedFor(List<Gem> gems, double size, Box board) {
        long seed = 1;
        for (Gem gem : gems) {
            long x = Math.round((gem.x - board.left) / size * 4);
            long y = Math.round((gem.y - board.top) / size * 4);
            seed = seed * 31 + (x + y * 41) * 13 + gem.color.ordinal() * 2 + (gem.bomb ? 1 : 0);
        }
        return seed;
    }
}

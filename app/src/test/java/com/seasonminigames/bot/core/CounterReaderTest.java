package com.seasonminigames.bot.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CounterReaderTest {
    static final Box BOARD = new Box(106, 454, 976, 1560);

    static int read(String image) {
        CounterReader.Reading r = new CounterReader().read(TestImages.load(image), BOARD);
        assertTrue("unsure reading " + r + " on " + image, r.ok());
        return r.value;
    }

    @Test public void readsTheMovesCounterInTheRecording() {
        assertEquals(50, read("start.jpg"));
        assertEquals(49, read("after_first_tap.jpg"));
        assertEquals(47, read("bombs.jpg"));
        assertEquals(41, read("exploding.jpg"));
        assertEquals(33, read("many_bombs.jpg"));
    }

    @Test public void findsTheCounterFromTheBoard() {
        GemDetector.Result r = new GemDetector().detect(TestImages.load("start.jpg"), null);
        assertEquals(50, new CounterReader().read(TestImages.load("start.jpg"), r.board).value);
    }
}

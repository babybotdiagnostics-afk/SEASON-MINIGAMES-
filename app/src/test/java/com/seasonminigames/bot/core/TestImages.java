package com.seasonminigames.bot.core;

import java.io.InputStream;
import java.lang.reflect.Method;

/**
 * Loads the screenshots in src/test/resources (taken from Brian's screen recording, 1080x2340).
 *
 * Android unit tests compile against android.jar, which has no javax.imageio, but the PC's Java that
 * runs the tests does. So the JPEG decoder is looked up when the test runs.
 */
final class TestImages {
    private TestImages() { }

    static Frame load(String name) {
        try (InputStream in = TestImages.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("missing test image " + name);
            Class<?> io = Class.forName("javax.imageio.ImageIO");
            Object img = io.getMethod("read", InputStream.class).invoke(null, in);
            Class<?> bi = img.getClass();
            int w = (Integer) bi.getMethod("getWidth").invoke(img);
            int h = (Integer) bi.getMethod("getHeight").invoke(img);
            Method getRGB = bi.getMethod("getRGB", int.class, int.class, int.class, int.class,
                int[].class, int.class, int.class);
            int[] px = (int[]) getRGB.invoke(img, 0, 0, w, h, null, 0, w);
            return new Frame(w, h, px);
        } catch (Exception e) {
            throw new IllegalStateException("couldn't load " + name, e);
        }
    }
}

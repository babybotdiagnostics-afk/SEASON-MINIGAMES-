package com.seasonminigames.bot.core;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Loads the screenshots in src/test/resources (taken from Brian's screen recording, 1080x2340). */
final class TestImages {
    private TestImages() { }

    static Frame load(String name) {
        try (InputStream in = TestImages.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IllegalStateException("missing test image " + name);
            BufferedImage img = ImageIO.read(in);
            int w = img.getWidth(), h = img.getHeight();
            return new Frame(w, h, img.getRGB(0, 0, w, h, null, 0, w));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

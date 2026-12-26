package com.minecraftcitiesnetwork.prettymap.players;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.jetbrains.annotations.NotNull;

/** Cuts the face out of a skin: 8 x 8 dots, with the hat laid over the head. */
final class Face {

    static final int SIZE = 8;
    /** Skins are 64 dots wide, and 64 high or, the old ones, 32. */
    private static final int SKIN = 64;
    private static final int HEAD_X = 8;
    private static final int HAT_X = 40;
    private static final int TOP = 8;
    private static final int HALF = 128;

    private Face() {
    }

    static byte @NotNull [] from(byte @NotNull [] skinPng) throws IOException {
        BufferedImage skin = read(skinPng);
        boolean hasHat = skin.getHeight() == SKIN || isOldHatUsed(skin);
        BufferedImage face = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int head = skin.getRGB(HEAD_X + x, TOP + y);
                face.setRGB(x, y, hasHat ? over(head, skin.getRGB(HAT_X + x, TOP + y)) : head);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // Straight to memory: ImageIO would otherwise write each picture to disk first
        try (ImageOutputStream png = new MemoryCacheImageOutputStream(out)) {
            ImageIO.write(face, "png", png);
        }
        return out.toByteArray();
    }

    /** Looks at the size first, so that a small file cannot unpack into a huge picture. */
    private static @NotNull BufferedImage read(byte @NotNull [] png) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
        if (!readers.hasNext()) {
            throw new IOException("This Java cannot read PNG pictures");
        }
        ImageReader reader = readers.next();
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            reader.setInput(in, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width != SKIN || height != SKIN && height != SKIN / 2) {
                throw new IOException("A skin cannot be " + width + " x " + height + " dots");
            }
            return reader.read(0);
        } catch (RuntimeException ex) {
            // The reader trips over some damaged files in its own ways
            throw new IOException("Not a skin", ex);
        } finally {
            reader.dispose();
        }
    }

    /** Old skins without a hat often have that part painted over. The game leaves it out when nothing in it is clear. */
    private static boolean isOldHatUsed(@NotNull BufferedImage skin) {
        for (int y = 0; y < skin.getHeight(); y++) {
            for (int x = SKIN / 2; x < SKIN; x++) {
                if (skin.getRGB(x, y) >>> 24 < HALF) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int over(int below, int above) {
        int alpha = above >>> 24;
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            int mixed = ((above >> shift & 255) * alpha + (below >> shift & 255) * (255 - alpha)) / 255;
            out |= mixed << shift;
        }
        return out;
    }
}

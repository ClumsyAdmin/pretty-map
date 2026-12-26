package com.minecraftcitiesnetwork.prettymap.shape;

import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;

/**
 * A picture of 16 x 16 dots, and what has to be known about it.
 *
 * @param dots  red, green, blue and alpha of each dot
 * @param solid whether nothing shines through anywhere
 * @param clear whether something shines through half, as with glass
 * @param mean  the mean red, green and blue of the dots that can be seen
 */
record Texture(byte @NotNull [] dots, boolean solid, boolean clear, int @NotNull [] mean) {

    static final int SIZE = 16;
    static final int BYTES = SIZE * SIZE * 4;
    static final Texture EMPTY = new Texture(new byte[BYTES], false, false, new int[3]);

    static @NotNull Texture of(@NotNull Picture picture) {
        boolean fits = picture.wide() == SIZE && picture.high() == SIZE;
        return of(fits ? picture.dots() : Shrink.to(picture.dots(), picture.wide(), picture.high(), SIZE));
    }

    /** @param moves whether it holds many steps one below the other */
    static @NotNull Picture picture(byte @NotNull [] png, boolean moves) throws IOException {
        // Straight from memory: ImageIO would otherwise write each picture to disk first
        ImageIO.setUseCache(false);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        if (image == null) {
            throw new IOException("not a picture");
        }
        int width = image.getWidth();
        // Pictures that move hold all their steps one below the other; the first will do
        int height = moves ? Math.min(width, image.getHeight()) : image.getHeight();
        return new Picture(width, height, colours(image, width, height));
    }

    private static @NotNull Texture of(float @NotNull [][] rgba) {
        byte[] dots = new byte[BYTES];
        int lowest = 255;
        boolean clear = false;
        long[] sum = new long[3];
        int count = 0;
        for (int i = 0; i < SIZE * SIZE; i++) {
            for (int c = 0; c < 4; c++) {
                dots[i * 4 + c] = (byte) Math.round(Math.min(255, Math.max(0, rgba[c][i])));
            }
            int alpha = dots[i * 4 + 3] & 255;
            lowest = Math.min(lowest, alpha);
            clear |= alpha > 25 && alpha < 230;
            if (alpha > 100) {
                for (int c = 0; c < 3; c++) {
                    sum[c] += dots[i * 4 + c] & 255;
                }
                count++;
            }
        }
        int[] mean = new int[3];
        if (count > 0) {
            // Empty dots take the mean colour, or dark seams would show from afar
            for (int c = 0; c < 3; c++) {
                mean[c] = (int) (sum[c] / count);
                for (int i = 0; i < SIZE * SIZE; i++) {
                    if ((dots[i * 4 + 3] & 255) < 5) {
                        dots[i * 4 + c] = (byte) mean[c];
                    }
                }
            }
        }
        return new Texture(dots, lowest == 255, clear, mean);
    }

    private static float @NotNull [][] colours(@NotNull BufferedImage image, int width, int height) {
        float[][] out = new float[4][width * height];
        // Java brightens grey pictures when asked for their colours, so those are read as they are stored
        boolean grey = image.getColorModel().getColorSpace().getType() == ColorSpace.TYPE_GRAY;
        Raster raster = image.getRaster();
        float scale = 255f / ((1 << image.getColorModel().getComponentSize(0)) - 1);
        for (int i = 0; i < width * height; i++) {
            int x = i % width;
            int y = i / width;
            int argb = image.getRGB(x, y);
            out[3][i] = argb >>> 24;
            for (int c = 0; c < 3; c++) {
                out[c][i] = grey ? raster.getSample(x, y, 0) * scale : argb >> 16 - 8 * c & 255;
            }
        }
        return out;
    }
}

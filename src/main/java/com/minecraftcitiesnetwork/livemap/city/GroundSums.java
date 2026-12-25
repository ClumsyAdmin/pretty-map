package com.minecraftcitiesnetwork.livemap.city;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** Turns the highest thing of every column into one height and one colour per 8 x 8 blocks. */
final class GroundSums {

    private final int[] heights = new int[Patch.SIZE * Patch.SIZE];
    private final float[][] sums = new float[4][Patch.Ground.SPOTS * Patch.Ground.SPOTS];

    void add(int x, int z, int height, float red, float green, float blue) {
        if (height == 0 || x < 0 || z < 0 || x >= Patch.SIZE || z >= Patch.SIZE) {
            return;
        }
        this.heights[z * Patch.SIZE + x] = height;
        int spot = z / Patch.Ground.SPOT * Patch.Ground.SPOTS + x / Patch.Ground.SPOT;
        this.sums[0][spot] += red;
        this.sums[1][spot] += green;
        this.sums[2][spot] += blue;
        this.sums[3][spot]++;
    }

    @NotNull Patch.Ground finish() {
        int[] now = this.heights;
        for (int size = Patch.SIZE; size > Patch.Ground.SPOTS; size /= 2) {
            now = half(now, size);
        }
        short[] heights = new short[now.length];
        int[] colours = new int[now.length];
        for (int i = 0; i < now.length; i++) {
            heights[i] = (short) now[i];
            float count = this.sums[3][i];
            colours[i] = count == 0 ? 0 : Math.round(this.sums[0][i] / count) << 16
                    | Math.round(this.sums[1][i] / count) << 8 | Math.round(this.sums[2][i] / count);
        }
        return new Patch.Ground(heights, colours);
    }

    /** The second highest of every four: a single mast does not make a tower, and a gap does not make a hole. */
    static int @NotNull [] half(int @NotNull [] heights, int size) {
        int[] out = new int[size / 2 * (size / 2)];
        int[] four = new int[4];
        for (int i = 0; i < out.length; i++) {
            int at = i / (size / 2) * 2 * size + i % (size / 2) * 2;
            four[0] = heights[at];
            four[1] = heights[at + 1];
            four[2] = heights[at + size];
            four[3] = heights[at + size + 1];
            Arrays.sort(four);
            out[i] = four[2];
        }
        return out;
    }
}

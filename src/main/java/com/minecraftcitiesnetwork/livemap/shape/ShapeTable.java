package com.minecraftcitiesnetwork.livemap.shape;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** All different faces and textures, each kept once. Numbers never change; new ones go to the end. */
final class ShapeTable {

    private static final int MOST = 65535;
    private static final int TINT_AT = 16;
    private static final int OVER = 1;
    private static final int GLASS = 2;
    private static final int SOLID = 4;

    private static final int NUMBERS = 19;

    /** A face as the page gets it, which is the same as another one with the same numbers. */
    private record Quad(double @NotNull [] numbers) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Quad quad && Arrays.equals(this.numbers, quad.numbers);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(this.numbers);
        }
    }

    private final Assets assets;
    private final List<double[]> quads = new ArrayList<>();
    private final Map<Quad, Integer> quadNumbers = new HashMap<>();
    private final List<Texture> textures = new ArrayList<>();
    private final Map<String, Integer> textureNumbers = new HashMap<>();

    ShapeTable(@NotNull Assets assets) {
        this.assets = assets;
    }

    /** Null when the face has no width or no height. */
    @Nullable Face face(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv, boolean locked,
                        double lift, @NotNull String textureName, int tint) {
        double[] corner = corners[1];
        double[] along = minus(corners[2], corner);
        double[] up = minus(corners[0], corner);
        double[] normal = {along[1] * up[2] - along[2] * up[1], along[2] * up[0] - along[0] * up[2],
                along[0] * up[1] - along[1] * up[0]};
        double length = Math.sqrt(normal[0] * normal[0] + normal[1] * normal[1] + normal[2] * normal[2]);
        int axis = 0;
        for (int i = 1; i < 3; i++) {
            axis = Math.abs(normal[i]) > Math.abs(normal[axis]) ? i : axis;
        }
        if (Math.abs(normal[axis]) <= 1e-3) {
            return null;
        }
        int side = axis * 2 + (normal[axis] > 0 ? 1 : 0);
        double[][] places = uv;
        if (locked) {
            places = new double[4][];
            for (int i = 0; i < 4; i++) {
                places[i] = Geometry.lockedUv(side, corners[i]);
            }
        }
        int texture = texture(textureName);
        boolean flush = Math.abs(corner[axis] - ((side & 1) == 1 ? 16 : 0)) < .01 && Math.abs(along[axis]) < .01
                && Math.abs(up[axis]) < .01;
        boolean cube = flush;
        double[] quad = new double[NUMBERS];
        int size = 0;
        for (int i = 0; i < 3; i++) {
            quad[size++] = round((corner[i] + normal[i] / length * lift) / 16);
            cube &= isWhole(along[i]) && isWhole(up[i]);
        }
        for (double[] vector : new double[][] {along, up, places[1], places[2], places[0]}) {
            for (double value : vector) {
                quad[size++] = round(value / 16);
            }
        }
        Texture picture = this.textures.get(texture);
        quad[size++] = texture;
        quad[size++] = tint;
        quad[size++] = side;
        quad[size] = (lift > 0 ? OVER : 0) | (textureName.contains("glass") ? GLASS : 0)
                | (picture.solid() ? SOLID : 0);
        return new Face(number(quad), side, flush, cube, texture, tint);
    }

    /** The same face in another shade. */
    @NotNull Face tinted(@NotNull Face face, int tint) {
        if (face.tint() == tint) {
            return face;
        }
        double[] quad = this.quads.get(face.quad()).clone();
        quad[TINT_AT] = tint;
        return new Face(number(quad), face.side(), face.flush(), face.cube(), face.texture(), tint);
    }

    private int number(double @NotNull [] numbers) {
        Quad quad = new Quad(numbers);
        Integer known = this.quadNumbers.get(quad);
        if (known != null) {
            return known;
        }
        if (this.quads.size() >= MOST) {
            throw new IllegalStateException("The resource packs have more than " + MOST + " different faces");
        }
        this.quads.add(numbers);
        this.quadNumbers.put(quad, this.quads.size() - 1);
        return this.quads.size() - 1;
    }

    private int texture(@NotNull String name) {
        return this.textureNumbers.computeIfAbsent(name, key -> {
            Texture texture = this.assets.texture(key);
            this.textures.add(texture == null ? Texture.EMPTY : texture);
            return this.textures.size() - 1;
        });
    }

    @NotNull Texture picture(int number) {
        return this.textures.get(number);
    }

    @NotNull List<double[]> quads() {
        return this.quads;
    }

    byte @NotNull [] pictures() {
        ByteArrayOutputStream out = new ByteArrayOutputStream(this.textures.size() * Texture.BYTES);
        this.textures.forEach(texture -> out.writeBytes(texture.dots()));
        return out.toByteArray();
    }

    private static boolean isWhole(double value) {
        return Math.abs(value) < .01 || Math.abs(value) > 15.99 && Math.abs(value) < 16.01;
    }

    private static double round(double value) {
        // Adding zero turns -0 into 0, which would otherwise count as another number
        return Math.floor(value * 1000 + .5) / 1000 + 0.0;
    }

    private static double @NotNull [] minus(double @NotNull [] a, double @NotNull [] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }
}

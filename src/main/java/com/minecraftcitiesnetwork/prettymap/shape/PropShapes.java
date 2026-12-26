package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The models of everything that stands in the world without being a block. Each is kept only once, however often and at
 * whatever angle it stands somewhere. Safe to use from several threads.
 */
public final class PropShapes {

    private static final int HEAD = 16;
    private static final int BYTES_PER_MODEL = 12;
    private static final int BYTES_PER_CORNER = 16;
    /** Corners are kept in such parts of a block, which leaves room for eight blocks to each side. */
    private static final int PARTS = 4096;
    private static final int WHITE = 0xffffff;
    /** The layers of a flat item, which the game cuts out of a sheet this thick. */
    private static final int LAYERS = 5;
    private static final double SHEET_FROM = 7.5;
    private static final double SHEET_TO = 8.5;
    /** From upper left, lower left, lower right, upper right to the order in which the page draws them. */
    private static final int[] ORDER = {1, 2, 0, 3};

    private final List<ItemLook> looks = new ArrayList<>();
    private final Map<String, Integer> numbers = new HashMap<>();
    private Assets assets;
    private ModelReader reader;
    private ItemModels items;
    /** For each look its faces. The same as long as the resource packs are. */
    private final List<List<Quad>> models = new ArrayList<>();
    private final Map<String, Picture> pictures = new HashMap<>();

    /** @param uv where each corner lies on the picture, from 0 to 16 */
    private record Quad(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv,
                        @NotNull String picture, int tint) {
    }

    /** @param known those met before, in their old order, so that pieces written with their numbers stay right */
    public PropShapes(@NotNull List<String> known) {
        known.forEach(line -> note(ItemLook.read(line)));
    }

    /** Reads all models from these resource packs from now on. */
    public synchronized void use(@NotNull Assets assets) {
        this.assets = assets;
        this.reader = new ModelReader(assets, new ShapeTable(assets));
        this.items = new ItemModels(assets);
        this.models.clear();
        this.pictures.clear();
    }

    /** @param look one line, as {@link ItemLook} writes it */
    public synchronized int numberOf(@NotNull String look) {
        Integer known = this.numbers.get(look);
        return known != null ? known : note(ItemLook.read(look));
    }

    private int note(@NotNull ItemLook look) {
        this.numbers.put(look.toString(), this.looks.size());
        this.looks.add(look);
        return this.looks.size() - 1;
    }

    public synchronized int count() {
        return this.looks.size();
    }

    public synchronized @NotNull List<String> names() {
        return this.looks.stream().map(ItemLook::toString).toList();
    }

    /** All models and their pictures as the page reads them; docs/map-format.md says how. Needs resource packs. */
    public synchronized byte @NotNull [] content() {
        for (int i = this.models.size(); i < this.looks.size(); i++) {
            this.models.add(read(this.looks.get(i)));
        }
        Atlas atlas = new Atlas(this.pictures);
        int faces = this.models.stream().mapToInt(List::size).sum();
        ByteBuffer out = ByteBuffer.allocate(HEAD + (this.models.size() * BYTES_PER_MODEL + 15 & ~15)
                + faces * 4 * BYTES_PER_CORNER + atlas.bytes()).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(this.models.size()).putInt(faces).putInt(atlas.wide()).putInt(atlas.high());
        int first = 0;
        for (List<Quad> model : this.models) {
            out.putInt(first).putInt(model.size()).putFloat(reach(model));
            first += model.size();
        }
        out.position(out.position() + 15 & ~15);
        for (List<Quad> model : this.models) {
            model.forEach(quad -> write(quad, atlas, out));
        }
        atlas.write(out);
        return out.array();
    }

    /** How far the model goes from its middle, in blocks. */
    private static float reach(@NotNull List<Quad> model) {
        double reach = 0;
        for (Quad quad : model) {
            for (double[] corner : quad.corners) {
                reach = Math.max(reach, Math.sqrt(dot(corner, corner)));
            }
        }
        return (float) reach;
    }

    private static void write(@NotNull Quad quad, @NotNull Atlas atlas, @NotNull ByteBuffer out) {
        double[] across = minus(quad.corners[2], quad.corners[1]);
        double[] up = minus(quad.corners[0], quad.corners[1]);
        double[] normal = {across[1] * up[2] - across[2] * up[1], across[2] * up[0] - across[0] * up[2],
                across[0] * up[1] - across[1] * up[0]};
        double length = Math.max(1e-9, Math.sqrt(dot(normal, normal)));
        for (int i : ORDER) {
            for (double place : quad.corners[i]) {
                out.putShort((short) Math.clamp(Math.round(place * PARTS), Short.MIN_VALUE, Short.MAX_VALUE));
            }
            for (double part : normal) {
                out.put((byte) Math.round(part / length * Byte.MAX_VALUE));
            }
            out.put((byte) (quad.tint >> 16)).put((byte) (quad.tint >> 8)).put((byte) quad.tint);
            atlas.writePlace(quad.picture, quad.uv, i, out);
        }
    }

    private @NotNull List<Quad> read(@NotNull ItemLook look) {
        List<Quad> quads = new ArrayList<>();
        for (ItemModels.Part part : this.items.of(look)) {
            List<Quad> own = new ArrayList<>();
            JsonArray elements = this.reader.elements(part.model());
            Map<String, String> textures = this.reader.textures(part.model());
            if (elements.isEmpty()) {
                addSheets(textures, part.tints(), own);
            }
            elements.forEach(element -> addElement(element.getAsJsonObject(), textures, part.tints(), own));
            JsonObject held = held(part.model(), look.place());
            for (Quad quad : own) {
                hold(quad.corners, quad.uv, held);
            }
            quads.addAll(own);
        }
        return quads;
    }

    private void addElement(@NotNull JsonObject element, @NotNull Map<String, String> textures,
                            @NotNull List<Integer> tints, @NotNull List<Quad> into) {
        if (!element.has("faces")) {
            return;
        }
        double[] from = ModelReader.numbers(element.getAsJsonArray("from"));
        double[] to = ModelReader.numbers(element.getAsJsonArray("to"));
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject("faces").entrySet()) {
            JsonObject face = entry.getValue().getAsJsonObject();
            String picture = picture(ModelReader.lookUp(textures,
                    face.has("texture") ? face.get("texture").getAsString() : ""));
            int side = List.of(ModelReader.SIDES).indexOf(entry.getKey());
            if (picture == null || side < 0) {
                continue;
            }
            double[][] corners = Geometry.corners(side, from, to);
            if (element.has("rotation")) {
                ModelReader.tilt(corners, element.getAsJsonObject("rotation"));
            }
            double[] box = face.has("uv") ? ModelReader.numbers(face.getAsJsonArray("uv"))
                    : Geometry.defaultUv(side, from, to);
            int tint = face.has("tintindex") ? face.get("tintindex").getAsInt() : -1;
            into.add(new Quad(corners, Geometry.uv(box, (int) ModelReader.number(face, "rotation") / 90), picture,
                    tint >= 0 && tint < tints.size() ? tints.get(tint) : WHITE));
        }
    }

    /** Flat items, seen from both sides. The game gives them edges as well, one dot thick. */
    private void addSheets(@NotNull Map<String, String> textures, @NotNull List<Integer> tints, @NotNull List<Quad> into) {
        double[] from = {0, 0, SHEET_FROM};
        double[] to = {16, 16, SHEET_TO};
        for (int layer = 0; layer < LAYERS; layer++) {
            String picture = picture(ModelReader.lookUp(textures, "layer" + layer));
            if (picture == null) {
                continue;
            }
            int tint = layer < tints.size() ? tints.get(layer) : WHITE;
            into.add(new Quad(Geometry.corners(5, from, to), Geometry.uv(new double[] {0, 0, 16, 16}, 0), picture, tint));
            into.add(new Quad(Geometry.corners(4, from, to), Geometry.uv(new double[] {16, 0, 0, 16}, 0), picture, tint));
        }
    }

    /** Returns the name when there is such a picture, and keeps the picture. */
    private @Nullable String picture(@Nullable String name) {
        if (name == null || name.isEmpty() || name.startsWith("#")) {
            return null;
        }
        if (!this.pictures.containsKey(name)) {
            Picture picture = this.assets.picture(name);
            if (picture == null) {
                return null;
            }
            this.pictures.put(name, picture);
        }
        return name;
    }

    /** How the model wants to be turned and sized when it is held like that. */
    private @Nullable JsonObject held(@NotNull String model, @NotNull String place) {
        for (JsonObject one : this.reader.parents(model)) {
            JsonObject display = one.getAsJsonObject("display");
            if (display != null && display.has(place)) {
                return display.getAsJsonObject(place);
            }
        }
        return null;
    }

    /** Puts the middle of the model into the middle of the place, in blocks, the way the game does. */
    private static void hold(double @NotNull [] @NotNull [] corners, double @NotNull [] @NotNull [] uv,
                             @Nullable JsonObject held) {
        double[] none = new double[3];
        double[] move = numbers(held, "translation", 0);
        double[] turn = numbers(held, "rotation", 0);
        double[] size = numbers(held, "scale", 1);
        for (double[] corner : corners) {
            for (int i = 0; i < 3; i++) {
                corner[i] = (corner[i] / 16 - .5) * Math.clamp(size[i], -4, 4);
            }
        }
        if (size[0] * size[1] * size[2] < 0) {
            // A mirrored face would look the other way
            for (double[][] list : List.of(corners, uv)) {
                swap(list, 0, 3);
                swap(list, 1, 2);
            }
        }
        for (int axis = 2; axis >= 0; axis--) {
            Geometry.rotate(corners, axis, turn[axis], none);
        }
        for (double[] corner : corners) {
            for (int i = 0; i < 3; i++) {
                corner[i] += Math.clamp(move[i], -80, 80) / 16;
            }
        }
        // What stands in the world shows its back to the way it looks
        Geometry.rotate(corners, 1, 180, none);
    }

    private static void swap(double @NotNull [] @NotNull [] list, int a, int b) {
        double[] kept = list[a];
        list[a] = list[b];
        list[b] = kept;
    }

    private static double @NotNull [] numbers(@Nullable JsonObject from, @NotNull String name, double otherwise) {
        return from != null && from.has(name) ? ModelReader.numbers(from.getAsJsonArray(name))
                : new double[] {otherwise, otherwise, otherwise};
    }

    private static double dot(double @NotNull [] a, double @NotNull [] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double @NotNull [] minus(double @NotNull [] a, double @NotNull [] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }
}

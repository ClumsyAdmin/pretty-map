package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads Minecraft's block models: what they are made of, turned the way the block stands. */
final class ModelReader {

    private static final String[] SIDES = {"west", "east", "down", "up", "north", "south"};
    private static final int DEEPEST = 20;
    private static final double[] MIDDLE = {8, 8, 8};

    private final Assets assets;
    private final ShapeTable table;

    ModelReader(@NotNull Assets assets, @NotNull ShapeTable table) {
        this.assets = assets;
        this.table = table;
    }

    /** A variant of a block: its model and how that is turned. */
    @NotNull List<Face> faces(@NotNull String block, @NotNull JsonObject variant) {
        String id = variant.get("model").getAsString();
        double[] turned = {number(variant, "x"), number(variant, "y"), number(variant, "z")};
        boolean locked = variant.has("uvlock") && variant.get("uvlock").getAsBoolean();
        return faces(block, elements(id), textures(id), turned, locked);
    }

    /** A plain box with the same texture all around. */
    @NotNull List<Face> box(@NotNull String block, @NotNull String texture, double @NotNull [] from,
                            double @NotNull [] to, int tint) {
        JsonObject faces = new JsonObject();
        for (String side : new String[] {"down", "up", "north", "south", "west", "east"}) {
            JsonObject face = new JsonObject();
            face.addProperty("texture", "#a");
            faces.add(side, face);
        }
        JsonObject element = new JsonObject();
        element.add("from", array(from));
        element.add("to", array(to));
        element.add("faces", faces);
        JsonArray elements = new JsonArray();
        elements.add(element);
        return faces(block, elements, Map.of("a", texture), new double[3], false).stream()
                .map(face -> this.table.tinted(face, tint)).toList();
    }

    @Nullable String particle(@NotNull String model) {
        return lookUp(textures(model), "particle");
    }

    private @NotNull List<JsonObject> parents(@NotNull String id) {
        List<JsonObject> chain = new ArrayList<>();
        String next = id;
        while (next != null && !next.startsWith("builtin") && chain.size() < DEEPEST) {
            JsonObject model = this.assets.model(next);
            if (model == null) {
                break;
            }
            chain.add(model);
            next = model.has("parent") ? model.get("parent").getAsString() : null;
        }
        return chain;
    }

    private @NotNull JsonArray elements(@NotNull String id) {
        for (JsonObject model : parents(id)) {
            if (model.has("elements")) {
                return model.getAsJsonArray("elements");
            }
        }
        return new JsonArray();
    }

    private @NotNull Map<String, String> textures(@NotNull String id) {
        Map<String, String> textures = new LinkedHashMap<>();
        for (JsonObject model : parents(id).reversed()) {
            if (model.has("textures")) {
                model.getAsJsonObject("textures").asMap().forEach((name, value) -> textures.put(name,
                        value.isJsonObject() ? value.getAsJsonObject().get("sprite").getAsString()
                                : value.getAsString()));
            }
        }
        return textures;
    }

    private static @Nullable String lookUp(@NotNull Map<String, String> textures, @NotNull String name) {
        String found = "#" + (name.startsWith("#") ? name.substring(1) : name);
        for (int i = 0; found != null && found.startsWith("#") && i < 9; i++) {
            found = textures.get(found.substring(1));
        }
        return found;
    }

    private @NotNull List<Face> faces(@NotNull String block, @NotNull JsonArray elements,
                                      @NotNull Map<String, String> textures, double @NotNull [] turned,
                                      boolean locked) {
        List<Face> out = new ArrayList<>();
        for (int n = 0; n < elements.size(); n++) {
            JsonObject element = elements.get(n).getAsJsonObject();
            if (!element.has("faces")) {
                continue;
            }
            double[] from = numbers(element.getAsJsonArray("from"));
            double[] to = numbers(element.getAsJsonArray("to"));
            // A layer in the same place as the first one lies a little above it, or the two would flicker
            boolean over = n > 0 && element.get("from").equals(elements.get(0).getAsJsonObject().get("from"));
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject("faces").entrySet()) {
                JsonObject face = entry.getValue().getAsJsonObject();
                String texture = lookUp(textures, face.has("texture") ? face.get("texture").getAsString() : "");
                if (texture == null || texture.isEmpty()) {
                    continue;
                }
                int side = List.of(SIDES).indexOf(entry.getKey());
                double[][] corners = Geometry.corners(side, from, to);
                if (element.has("rotation")) {
                    tilt(corners, element.getAsJsonObject("rotation"));
                }
                double[][] uv = Geometry.uv(face.has("uv") ? numbers(face.getAsJsonArray("uv"))
                        : Geometry.defaultUv(side, from, to), (int) number(face, "rotation") / 90);
                for (int axis = 0; axis < 3; axis++) {
                    if (turned[axis] != 0) {
                        Geometry.rotate(corners, axis, -turned[axis], MIDDLE);
                    }
                }
                int tint = face.has("tintindex") ? Tints.of(block) : 0;
                Face made = this.table.face(corners, uv, locked, over ? .02 * n : 0, texture, tint);
                if (made != null) {
                    out.add(made);
                }
            }
        }
        return out;
    }

    private static void tilt(double @NotNull [] @NotNull [] corners, @NotNull JsonObject rotation) {
        double[] origin = rotation.has("origin") ? numbers(rotation.getAsJsonArray("origin")) : MIDDLE;
        boolean rescale = rotation.has("rescale") && rotation.get("rescale").getAsBoolean();
        for (int axis = 0; axis < 3; axis++) {
            String name = String.valueOf((char) ('x' + axis));
            double angle = rotation.has("axis")
                    ? rotation.get("axis").getAsString().equals(name) ? number(rotation, "angle") : 0
                    : number(rotation, name);
            if (angle == 0) {
                continue;
            }
            Geometry.rotate(corners, axis, angle, origin);
            if (rescale) {
                Geometry.stretch(corners, axis, 1 / Math.cos(Math.toRadians(angle)), origin);
            }
        }
    }

    private static double number(@NotNull JsonObject from, @NotNull String name) {
        return from.has(name) ? from.get(name).getAsDouble() : 0;
    }

    private static double @NotNull [] numbers(@NotNull JsonArray array) {
        double[] out = new double[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsDouble();
        }
        return out;
    }

    private static @NotNull JsonArray array(double @NotNull [] numbers) {
        JsonArray out = new JsonArray();
        for (double number : numbers) {
            out.add(number);
        }
        return out;
    }
}

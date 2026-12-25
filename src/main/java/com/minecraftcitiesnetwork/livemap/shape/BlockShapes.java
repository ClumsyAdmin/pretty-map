package com.minecraftcitiesnetwork.livemap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.livemap.city.Looks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.regex.Pattern;
import java.util.stream.DoubleStream;
import org.jetbrains.annotations.NotNull;

/** The shape, colour and other facts of every kind of block the map has met. Safe to use from several threads. */
public final class BlockShapes implements Looks {

    private static final int MOST = 65534;
    private static final Pattern FLUID = Pattern.compile("water|lava|bubble_column");
    private static final Pattern UNSEEN = Pattern.compile("(cave_|void_)?air|light|barrier|structure_void|moving_piston");
    private static final Pattern WET = Pattern.compile("kelp|kelp_plant|seagrass|tall_seagrass");
    private static final Pattern MERGES = Pattern.compile("glass|leaves|ice$|slime|honey|copper_grate");
    private static final Pattern BOXED = Pattern.compile("chest|shulker|decorated_pot");
    private static final Pattern HEAD = Pattern.compile("head|skull");
    private static final Pattern THIN = Pattern.compile(
            "rail|torch|grass|flower|petals|button|pressure_plate|carpet|lantern|chain|rod");
    private static final int DEEP_WATER = 37 << 16 | 104 << 8 | 114;

    private final Assets assets;
    private final Function<String, Map<String, String>> defaults;
    private final ShapeTable table;
    private final ModelReader reader;
    private final List<String> names = new ArrayList<>();
    private final Map<String, Integer> numbers = new HashMap<>();
    private final List<Entry> entries = new ArrayList<>();
    // Read from other threads without a lock, so they are swapped whole when they grow
    private volatile Facts facts = new Facts(new byte[0], new int[0], new float[0]);

    private record Facts(byte @NotNull [] kinds, int @NotNull [] colours, float @NotNull [] fills) {
    }

    private record Entry(@NotNull List<Face> faces, boolean solid, boolean merges, boolean fluid, int colour,
                         boolean hasColour) {
    }

    /** How a face lies, for the page: its side in the lowest three bits, and then these. */
    private static final int FLUSH = 8;
    private static final int COVERS = 16;
    private static final int CLEAR = 32;
    private static final int QUAD_NUMBERS = 19;

    private static final int SOLID = 1;
    private static final int GLASS = 2;
    private static final int WATER = 4;

    /**
     * @param defaults the properties a block has when nothing else is said, by its name. Worlds leave those out
     * @param known    the kinds met before, in their old order, so that pieces written with them stay right
     */
    public BlockShapes(@NotNull Assets assets, @NotNull Function<String, Map<String, String>> defaults,
                       @NotNull List<String> known) {
        this.assets = assets;
        this.defaults = defaults;
        this.table = new ShapeTable(assets);
        this.reader = new ModelReader(assets, this.table);
        numberOf("minecraft:air");
        numberOf("minecraft:water");
        known.forEach(this::numberOf);
    }

    @Override
    public synchronized int numberOf(@NotNull String state) {
        Integer known = this.numbers.get(state);
        if (known != null) {
            return known;
        }
        String name = state.contains("[") ? state.substring(0, state.indexOf('[')) : state;
        String plain = name.replace("minecraft:", "");
        if (!plain.equals("air") && UNSEEN.matcher(plain).matches() && plain.endsWith("air")) {
            this.numbers.put(state, AIR);
            return AIR;
        }
        int number = this.names.size();
        if (number >= MOST) {
            throw new IllegalStateException("The world has more than " + MOST + " kinds of block");
        }
        Entry entry = read(name, plain, properties(name, state));
        this.names.add(state);
        this.entries.add(entry);
        remember(number, name, plain, entry);
        this.numbers.put(state, number);
        return number;
    }

    private void remember(int number, @NotNull String name, @NotNull String plain, @NotNull Entry entry) {
        Facts old = this.facts;
        Facts now = old;
        if (number >= old.kinds.length) {
            int size = Math.max(1024, number * 2);
            now = new Facts(Arrays.copyOf(old.kinds, size), Arrays.copyOf(old.colours, size),
                    Arrays.copyOf(old.fills, size));
        }
        boolean lava = plain.equals("lava");
        now.kinds[number] = (byte) ((entry.solid ? SOLID : 0) | (name.contains("glass") ? GLASS : 0)
                | (name.startsWith("minecraft:water") ? WATER : 0));
        now.colours[number] = entry.fluid && !lava ? DEEP_WATER : entry.colour;
        now.fills[number] = entry.fluid ? 1 : !entry.hasColour ? 0 : entry.solid || entry.merges ? 1
                : entry.faces.size() > 4 && !THIN.matcher(name).find() ? .6f : 0;
        this.facts = now;
    }

    private @NotNull Map<String, String> properties(@NotNull String name, @NotNull String state) {
        Map<String, String> properties = new TreeMap<>(this.defaults.apply(name));
        int from = state.indexOf('[');
        if (from >= 0) {
            for (String pair : state.substring(from + 1, state.length() - 1).split(",")) {
                String[] parts = pair.split("=", 2);
                properties.put(parts[0], parts[parts.length - 1]);
            }
        }
        return properties;
    }

    private @NotNull Entry read(@NotNull String name, @NotNull String plain, @NotNull Map<String, String> properties) {
        if (UNSEEN.matcher(plain).matches()) {
            return new Entry(List.of(), false, false, false, 0, false);
        }
        if (FLUID.matcher(plain).matches()) {
            return fluid(name, plain.equals("lava"), Integer.parseInt(properties.getOrDefault("level", "0")));
        }
        List<Face> faces = new ArrayList<>();
        JsonObject file = BlockStates.choose(this.assets.blockStates(name), properties);
        if (file != null) {
            for (JsonObject variant : BlockStates.variants(file, properties)) {
                faces.addAll(this.reader.faces(name, variant));
            }
            if (faces.isEmpty()) {
                faces.addAll(standIn(name, plain, file));
            }
        }
        boolean merges = MERGES.matcher(plain).find() && !plain.contains("pane");
        return entry(faces, merges, false);
    }

    private @NotNull Entry fluid(@NotNull String name, boolean lava, int level) {
        double high = level > 0 && level < 8 ? 14 - level * 1.7 : 14.2;
        List<Face> faces = new ArrayList<>();
        for (Face face : this.reader.box(name, lava ? "block/lava_still" : "block/water_still", new double[3],
                new double[] {16, high, 16}, lava ? 0 : Tints.WATER)) {
            faces.add(new Face(face.quad(), face.side(), face.side() != 3, face.cube(), face.texture(), face.tint()));
        }
        return entry(faces, false, true);
    }

    /** Chests, heads and the like are drawn by the game itself and have no model: a box has to do. */
    private @NotNull List<Face> standIn(@NotNull String name, @NotNull String plain, @NotNull JsonObject file) {
        JsonObject variants = file.getAsJsonObject("variants");
        if (variants == null || variants.isEmpty()) {
            return List.of();
        }
        JsonElement first = variants.entrySet().iterator().next().getValue();
        String texture = this.reader.particle(BlockStates.first(first).get("model").getAsString());
        if (texture == null) {
            return List.of();
        }
        if (BOXED.matcher(plain).find()) {
            boolean whole = plain.contains("shulker");
            return this.reader.box(name, texture, whole ? new double[3] : new double[] {1, 0, 1},
                    whole ? new double[] {16, 16, 16} : new double[] {15, 14, 15}, 0);
        }
        return HEAD.matcher(plain).find()
                ? this.reader.box(name, texture, new double[] {4, 0, 4}, new double[] {12, 8, 12}, 0) : List.of();
    }

    private @NotNull Entry entry(@NotNull List<Face> faces, boolean merges, boolean fluid) {
        int covered = 0;
        double[] sum = new double[3];
        int count = 0;
        for (Face face : faces) {
            Texture texture = this.table.picture(face.texture());
            if (face.cube() && texture.solid()) {
                covered |= 1 << face.side();
            }
            if (face.side() == 3 || faces.size() < 5) {
                for (int i = 0; i < 3; i++) {
                    sum[i] += texture.mean()[i] * Tints.SHADES[face.tint()][i];
                }
                count++;
            }
        }
        int colour = count == 0 ? 0 : (int) (sum[0] / count) << 16 | (int) (sum[1] / count) << 8
                | (int) (sum[2] / count);
        return new Entry(List.copyOf(faces), covered == 63, merges, fluid, colour, count > 0);
    }

    @Override
    public boolean isSolid(int state) {
        return is(state, SOLID);
    }

    @Override
    public boolean isGlass(int state) {
        return is(state, GLASS);
    }

    @Override
    public boolean isWater(int state) {
        return is(state, WATER);
    }

    private boolean is(int state, int kind) {
        byte[] kinds = this.facts.kinds;
        return state < kinds.length && (kinds[state] & kind) != 0;
    }

    @Override
    public int colour(int state) {
        return this.facts.colours[state];
    }

    @Override
    public float fill(int state) {
        return this.facts.fills[state];
    }

    /** Changes when a kind of block fills its place, shines or is coloured in another way than before. */
    public synchronized long fingerprint(int count) {
        long sum = 17;
        for (int i = 0; i < count; i++) {
            sum = sum * 31 + this.facts.kinds[i];
            sum = sum * 31 + this.facts.colours[i];
            sum = sum * 31 + Float.floatToIntBits(this.facts.fills[i]);
        }
        return sum;
    }

    public synchronized int count() {
        return this.names.size();
    }

    public synchronized @NotNull List<String> names() {
        return List.copyOf(this.names);
    }

    /** All textures, one after the other. */
    public synchronized byte @NotNull [] textures() {
        return this.table.pictures();
    }

    /** The shapes as the page reads them. */
    public synchronized @NotNull String json() {
        StringBuilder out = new StringBuilder(1 << 20);
        out.append("{\"water\":").append(this.numbers.get("minecraft:water")).append(",\"tints\":[");
        for (double[] shade : Tints.SHADES) {
            list(out, Arrays.stream(shade)).append(',');
        }
        end(out).append(",\"quads\":[");
        List<double[]> quads = this.table.quads();
        for (int i = 0; i < QUAD_NUMBERS; i++) {
            int column = i;
            list(out, quads.stream().mapToDouble(quad -> quad[column])).append(',');
        }
        end(out);
        entries(out, "faces", entry -> entry.faces.size());
        entries(out, "solid", entry -> entry.solid ? 1 : 0);
        entries(out, "joins", entry -> entry.merges ? 1 : 0);
        entries(out, "fluid", entry -> entry.fluid ? 1 : 0);
        int count = this.entries.stream().mapToInt(entry -> entry.faces.size()).sum();
        double[] steps = new double[count];
        double[] places = new double[count];
        int at = 0;
        int last = 0;
        for (Entry entry : this.entries) {
            for (Face face : entry.faces) {
                boolean clear = this.table.picture(face.texture()).clear() || entry.fluid && face.tint() == Tints.WATER;
                steps[at] = face.quad() - last;
                places[at++] = face.side() | (face.flush() ? FLUSH : 0) | (face.cube() ? COVERS : 0)
                        | (clear ? CLEAR : 0);
                last = face.quad();
            }
        }
        list(out.append(",\"faceQuads\":"), Arrays.stream(steps));
        list(out.append(",\"facePlaces\":"), Arrays.stream(places));
        return out.append('}').toString();
    }

    private void entries(@NotNull StringBuilder out, @NotNull String name, @NotNull ToIntFunction<Entry> number) {
        list(out.append(",\"").append(name).append("\":"), this.entries.stream().mapToInt(number).asDoubleStream());
    }

    private static @NotNull StringBuilder list(@NotNull StringBuilder out, @NotNull DoubleStream numbers) {
        out.append('[');
        numbers.forEach(number -> {
            if (number == Math.rint(number)) {
                out.append((int) number);
            } else {
                out.append(number);
            }
            out.append(',');
        });
        return end(out);
    }

    private static @NotNull StringBuilder end(@NotNull StringBuilder out) {
        if (out.charAt(out.length() - 1) == ',') {
            out.setLength(out.length() - 1);
        }
        return out.append(']');
    }
}

package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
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
    /** So thin that it only paints what it lies on. */
    private static final Pattern FLAT = Pattern.compile("(minecraft:)?(snow(\\[layers=[12]])?|\\w+_carpet(\\[.*)?)");
    private static final int DEEP_WATER = 37 << 16 | 104 << 8 | 114;

    private final Assets assets;
    private final Function<String, Map<String, String>> defaults;
    private final ShapeTable table;
    private final ModelReader reader;
    private final List<String> names = new ArrayList<>();
    /** A number is in here only once all facts about it are, so whoever finds one needs no lock. */
    private final Map<String, Integer> numbers = new ConcurrentHashMap<>();
    private final List<Entry> entries = new ArrayList<>();
    // Read from other threads without a lock, so they are swapped whole when they grow
    private volatile Facts facts = new Facts(new byte[0], new int[0], new float[0]);

    private final NumberRows shadeRows = new NumberRows(Tints.SHADES.length);
    private final NumberRows quadRows = new NumberRows(ShapeTable.NUMBERS);
    private final NumberRows entryRows = new NumberRows(ENTRY_ROWS.size());
    private int writtenQuads;
    private int writtenEntries;
    private int lastQuad;
    private int textLength;

    private record Facts(byte @NotNull [] kinds, int @NotNull [] colours, float @NotNull [] fills) {
    }

    /**
     * @param fluid  whether it is water or lava itself
     * @param wet    whether water or lava is where it is, so also what stands in water
     * @param own    how many of the faces are its own, and not those of the water around it
     * @param hasTop whether it has a face that looks up, or is as simple as grass
     */
    private record Entry(@NotNull List<Face> faces, boolean solid, boolean merges, boolean fluid, boolean wet, int own, int colour,
                         boolean hasTop) {
    }

    /** How a face lies, for the page: its side in the lowest three bits, and then these. */
    private static final int DOWN = 2;
    private static final int UP = 3;
    private static final int FLUSH = 8;
    private static final int COVERS = 16;
    private static final int CLEAR = 32;
    private static final int FLUID_FACE = 64;
    /** A side of water or lava for where there is more of it above. */
    private static final int BELOW_MORE = 128;
    /** One number for each kind of block in the first four, one for each of its faces in the others. */
    private static final List<String> ENTRY_ROWS = List.of("faces", "solid", "joins", "fluid", "faceQuads", "facePlaces");

    private static final int SOLID = 1;
    private static final int GLASS = 2;
    private static final int WATER = 4;
    private static final int COVER = 8;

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
        for (int i = 0; i < Tints.SHADES.length; i++) {
            for (double part : Tints.SHADES[i]) {
                this.shadeRows.add(i, part);
            }
        }
        numberOf("minecraft:air");
        numberOf("minecraft:water");
        known.forEach(this::numberOf);
    }

    @Override
    public int numberOf(@NotNull String state) {
        // Several threads ask for the same few all the time
        Integer known = this.numbers.get(state);
        return known != null ? known : learn(state);
    }

    private synchronized int learn(@NotNull String state) {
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
        remember(number, name, FLAT.matcher(state).matches(), entry);
        this.numbers.put(state, number);
        return number;
    }

    private void remember(int number, @NotNull String name, boolean flat, @NotNull Entry entry) {
        Facts old = this.facts;
        Facts now = old;
        if (number >= old.kinds.length) {
            int size = Math.max(1024, number * 2);
            now = new Facts(Arrays.copyOf(old.kinds, size), Arrays.copyOf(old.colours, size),
                    Arrays.copyOf(old.fills, size));
        }
        boolean lava = name.equals("minecraft:lava");
        now.kinds[number] = (byte) ((entry.solid ? SOLID : 0) | (name.contains("glass") ? GLASS : 0)
                | (name.startsWith("minecraft:water") ? WATER : 0) | (flat ? COVER : 0));
        now.colours[number] = entry.fluid && !lava ? DEEP_WATER : entry.colour;
        now.fills[number] = entry.fluid ? 1 : flat || !entry.hasTop ? 0 : entry.solid || entry.merges ? 1
                : entry.own > 4 && !THIN.matcher(name).find() ? .6f : 0;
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
            return new Entry(List.of(), false, false, false, false, 0, 0, false);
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
        Entry dry = entry(faces, merges, false);
        boolean standsInWater = WET.matcher(plain).matches() || "true".equals(properties.get("waterlogged"));
        return standsInWater && !dry.solid ? inWater(dry) : dry;
    }

    /** The same block with the water around it, or the water beside it would end there with a wall. From afar it stays as it is. */
    private @NotNull Entry inWater(@NotNull Entry dry) {
        List<Face> faces = new ArrayList<>(dry.faces);
        faces.addAll(fluid("minecraft:water", false, 0).faces);
        return new Entry(List.copyOf(faces), false, dry.merges, false, true, dry.own, dry.colour, dry.hasTop);
    }

    private @NotNull Entry fluid(@NotNull String name, boolean lava, int level) {
        double high = level > 0 && level < 8 ? 14 - level * 1.7 : 14.2;
        List<Face> faces = new ArrayList<>();
        for (Face face : fluidBox(name, lava, high)) {
            faces.add(new Face(face.quad(), face.side(), face.side() != UP, face.cube(), face.texture(), face.tint(), FLUID_FACE));
        }
        for (Face face : fluidBox(name, lava, 16)) {
            if (face.side() != UP && face.side() != DOWN) {
                faces.add(new Face(face.quad(), face.side(), true, false, face.texture(), face.tint(), FLUID_FACE | BELOW_MORE));
            }
        }
        return entry(faces, false, true);
    }

    private @NotNull List<Face> fluidBox(@NotNull String name, boolean lava, double high) {
        return this.reader.box(name, lava ? "block/lava_still" : "block/water_still", new double[3],
                new double[] {16, high, 16}, lava ? 0 : Tints.WATER);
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
        // Crops have none, and are seen from the side
        boolean hasTop = faces.size() < 5 && !faces.isEmpty() || faces.stream().anyMatch(face -> face.side() == 3);
        for (Face face : faces) {
            Texture texture = this.table.picture(face.texture());
            if (face.cube() && texture.solid()) {
                covered |= 1 << face.side();
            }
            if (face.side() == 3 || faces.size() < 5 || !hasTop) {
                for (int i = 0; i < 3; i++) {
                    sum[i] += texture.mean()[i] * Tints.SHADES[face.tint()][i];
                }
                count++;
            }
        }
        int colour = count == 0 ? 0 : (int) (sum[0] / count) << 16 | (int) (sum[1] / count) << 8
                | (int) (sum[2] / count);
        return new Entry(List.copyOf(faces), covered == 63, merges, fluid, fluid, faces.size(), colour, hasTop);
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

    @Override
    public float cover(int state) {
        return is(state, COVER) ? 1 : Looks.super.cover(state);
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
        writeNew();
        StringBuilder out = new StringBuilder(this.textLength + 1024);
        out.append("{\"water\":").append(this.numbers.get("minecraft:water")).append(",\"tints\":[");
        for (int i = 0; i < Tints.SHADES.length; i++) {
            this.shadeRows.write(i, i == 0 ? out : out.append(','));
        }
        out.append("],\"quads\":[");
        for (int i = 0; i < ShapeTable.NUMBERS; i++) {
            this.quadRows.write(i, i == 0 ? out : out.append(','));
        }
        out.append(']');
        for (int i = 0; i < ENTRY_ROWS.size(); i++) {
            this.entryRows.write(i, out.append(",\"").append(ENTRY_ROWS.get(i)).append("\":"));
        }
        this.textLength = out.length();
        return out.append('}').toString();
    }

    private void writeNew() {
        List<double[]> quads = this.table.quads();
        for (; this.writtenQuads < quads.size(); this.writtenQuads++) {
            for (int i = 0; i < ShapeTable.NUMBERS; i++) {
                this.quadRows.add(i, quads.get(this.writtenQuads)[i]);
            }
        }
        for (; this.writtenEntries < this.entries.size(); this.writtenEntries++) {
            Entry entry = this.entries.get(this.writtenEntries);
            int[] facts = {entry.faces.size(), entry.solid ? 1 : 0, entry.merges ? 1 : 0, entry.wet ? 1 : 0};
            for (int i = 0; i < facts.length; i++) {
                this.entryRows.add(i, facts[i]);
            }
            for (Face face : entry.faces) {
                boolean clear = this.table.picture(face.texture()).clear() || entry.wet && face.tint() == Tints.WATER;
                this.entryRows.add(facts.length, face.quad() - this.lastQuad);
                this.entryRows.add(facts.length + 1,
                        face.side() | (face.flush() ? FLUSH : 0) | (face.cube() ? COVERS : 0) | (clear ? CLEAR : 0) | face.fluid());
                this.lastQuad = face.quad();
            }
        }
    }
}

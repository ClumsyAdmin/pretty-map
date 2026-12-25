package com.minecraftcitiesnetwork.livemap.anvil;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Takes the blocks out of a saved chunk and steps over everything else, which is most of it. */
final class ChunkNbt {

    private static final int BYTE_ARRAY = 7;
    private static final int STRING = 8;
    private static final int LIST = 9;
    private static final int COMPOUND = 10;
    private static final int INT_ARRAY = 11;
    private static final int LONG_ARRAY = 12;

    private final ByteBuffer in;

    private ChunkNbt(@NotNull ByteBuffer in) {
        this.in = in;
    }

    static @NotNull List<ChunkSection> sections(byte @NotNull [] nbt) {
        ChunkNbt reader = new ChunkNbt(ByteBuffer.wrap(nbt));
        reader.in.get();
        reader.string();
        List<ChunkSection> sections = new ArrayList<>();
        for (int type = reader.in.get(); type != 0; type = reader.in.get()) {
            if (reader.string().equals("sections") && type == LIST) {
                int kind = reader.in.get();
                for (int left = reader.in.getInt(); left > 0; left--) {
                    ChunkSection section = kind == COMPOUND ? reader.section() : null;
                    if (section != null) {
                        sections.add(section);
                    }
                }
            } else {
                reader.skip(type);
            }
        }
        return sections;
    }

    private @Nullable ChunkSection section() {
        int y = 0;
        Object blocks = null;
        for (int type = this.in.get(); type != 0; type = this.in.get()) {
            switch (string()) {
                case "Y" -> y = ((Number) value(type)).intValue();
                case "block_states" -> blocks = value(type);
                default -> skip(type);
            }
        }
        // A section of one kind of block may be saved as the bare list of its kinds.
        Object palette = blocks instanceof Map<?, ?> map ? map.get("palette") : blocks;
        long[] data = blocks instanceof Map<?, ?> map ? (long[]) map.get("data") : null;
        if (!(palette instanceof List<?> kinds) || kinds.isEmpty()) {
            return null;
        }
        return new ChunkSection(y, kinds.stream().map(ChunkNbt::stateName).toArray(String[]::new), data);
    }

    /** The block's name with its properties in alphabetical order, as {@code name[a=1,b=2]}. */
    private static @NotNull String stateName(@Nullable Object kind) {
        if (!(kind instanceof Map<?, ?> map)) {
            return String.valueOf(kind);
        }
        Object name = first(map, "Name", "id", "");
        Object properties = first(map, "Properties", "properties", "Properties");
        if (!(properties instanceof Map<?, ?> values) || values.isEmpty()) {
            return String.valueOf(name);
        }
        StringBuilder out = new StringBuilder(String.valueOf(name)).append('[');
        new TreeMap<>(values).forEach((key, value) -> out.append(key).append('=').append(value).append(','));
        out.setCharAt(out.length() - 1, ']');
        return out.toString();
    }

    private static @Nullable Object first(@NotNull Map<?, ?> map, @NotNull String... keys) {
        for (String key : keys) {
            if (map.get(key) != null) {
                return map.get(key);
            }
        }
        return null;
    }

    private @NotNull Object value(int type) {
        return switch (type) {
            case 1 -> this.in.get();
            case 2 -> this.in.getShort();
            case 3 -> this.in.getInt();
            case 4 -> this.in.getLong();
            case 5 -> this.in.getFloat();
            case 6 -> this.in.getDouble();
            case STRING -> string();
            case LIST -> {
                int kind = this.in.get();
                int count = this.in.getInt();
                List<Object> list = new ArrayList<>(Math.max(0, Math.min(count, 4096)));
                for (int i = 0; i < count; i++) {
                    list.add(value(kind));
                }
                yield list;
            }
            case COMPOUND -> {
                Map<String, Object> map = new LinkedHashMap<>();
                for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
                    String name = string();
                    map.put(name, value(kind));
                }
                yield map;
            }
            case LONG_ARRAY -> {
                long[] longs = new long[this.in.getInt()];
                this.in.asLongBuffer().get(longs);
                move(longs.length * 8);
                yield longs;
            }
            default -> {
                skip(type);
                yield "";
            }
        };
    }

    private void skip(int type) {
        switch (type) {
            case 1 -> move(1);
            case 2 -> move(2);
            case 3, 5 -> move(4);
            case 4, 6 -> move(8);
            case BYTE_ARRAY -> move(this.in.getInt());
            case STRING -> move(this.in.getShort() & 0xffff);
            case INT_ARRAY -> move(this.in.getInt() * 4);
            case LONG_ARRAY -> move(this.in.getInt() * 8);
            case LIST -> {
                int kind = this.in.get();
                for (int left = this.in.getInt(); left > 0; left--) {
                    skip(kind);
                }
            }
            case COMPOUND -> {
                for (int kind = this.in.get(); kind != 0; kind = this.in.get()) {
                    move(this.in.getShort() & 0xffff);
                    skip(kind);
                }
            }
            default -> throw new IllegalArgumentException("Unknown kind of data in a chunk: " + type);
        }
    }

    private void move(int bytes) {
        this.in.position(this.in.position() + bytes);
    }

    private @NotNull String string() {
        int length = this.in.getShort() & 0xffff;
        String text = new String(this.in.array(), this.in.position(), length, StandardCharsets.UTF_8);
        move(length);
        return text;
    }
}

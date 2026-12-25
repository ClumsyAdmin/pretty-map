package com.minecraftcitiesnetwork.livemap.anvil;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.DeflaterOutputStream;
import org.jetbrains.annotations.NotNull;

/** Writes small worlds: every chunk is one section of one kind of block, with a second kind in the first place. */
public final class TestWorld {

    private static final int SECTOR = 4096;

    private TestWorld() {
    }

    /** All chunks of region 0, 0. */
    public static void write(@NotNull Path folder, int savedAt, @NotNull String block, @NotNull String first)
            throws IOException {
        byte[] chunk = chunk(block, first);
        ByteBuffer file = ByteBuffer.allocate(SECTOR * (2 + RegionFolder.CHUNKS));
        for (int i = 0; i < RegionFolder.CHUNKS; i++) {
            file.putInt(i * 4, 2 + i << 8 | 1);
            file.putInt(SECTOR + i * 4, savedAt);
            file.position((2 + i) * SECTOR).putInt(chunk.length + 1).put((byte) 2).put(chunk);
        }
        Files.createDirectories(folder);
        Files.write(folder.resolve("r.0.0.mca"), file.array());
    }

    private static byte @NotNull [] chunk(@NotNull String block, @NotNull String first) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            // Something to step over
            out.writeByte(11);
            out.writeUTF("Heightmaps");
            out.writeInt(2);
            out.writeLong(5);
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF("Y");
            out.writeByte(4);
            out.writeByte(10);
            out.writeUTF("block_states");
            out.writeByte(9);
            out.writeUTF("palette");
            out.writeByte(10);
            out.writeInt(2);
            for (String name : new String[] {block, first}) {
                out.writeByte(8);
                out.writeUTF("Name");
                out.writeUTF(name);
                out.writeByte(10);
                out.writeUTF("Properties");
                out.writeByte(8);
                out.writeUTF("b");
                out.writeUTF("2");
                out.writeByte(8);
                out.writeUTF("a");
                out.writeUTF("1");
                out.writeByte(0);
                out.writeByte(0);
            }
            out.writeByte(12);
            out.writeUTF("data");
            out.writeInt(256);
            out.writeLong(1);
            for (int i = 1; i < 256; i++) {
                out.writeLong(0);
            }
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        return bytes.toByteArray();
    }
}

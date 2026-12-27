package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32C;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The files of the page, packed once. Browsers may keep its scripts for good, as index.html names them by a folder that
 * is another one as soon as any of them is different. In there they find each other as they do without it.
 */
final class PageFiles {

    static final String START = "/index.html";
    private static final Pattern NAME = Pattern.compile("/[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(js|css|html|woff2|png|webp|svg)");
    private static final Pattern FOLDER = Pattern.compile("/page/([0-9a-f]{1,8})(/.+)");
    /** How index.html and the scripts name a script. */
    private static final Pattern SCRIPT = Pattern.compile("(['\"])(?:\\./)?([a-z0-9-]+\\.(?:js|css))\\1");

    /** @param isFixed whether nothing else will ever have the same address */
    record PageFile(@NotNull String name, byte @NotNull [] packed, boolean isFixed) {
    }

    private record Start(@NotNull String known, @NotNull PageFile file) {
    }

    /** Where index.html takes what the server knows already. */
    private static final String KNOWN = "const known = null;";

    private final String version;
    private final String start;
    private volatile Start last;
    private final Map<String, byte[]> packed = new ConcurrentHashMap<>();

    PageFiles() throws IOException {
        String start = new String(read(START), StandardCharsets.UTF_8);
        this.version = versionOf(start);
        this.start = SCRIPT.matcher(start).replaceAll("$1page/" + this.version + "/$2$1");
        if (!this.start.contains(KNOWN)) {
            throw new IOException("index.html does not take what the server knows");
        }
    }

    /** Another one whenever any script is another one. */
    @NotNull String version() {
        return this.version;
    }

    /** index.html with this in it. */
    @NotNull PageFile start(@NotNull String known) throws IOException {
        Start now = this.last;
        if (now == null || !now.known.equals(known)) {
            // Names of worlds may hold anything, but nothing may end the script
            String page = this.start.replace(KNOWN, "const known = " + known.replace("<", "\\u003c") + ";");
            now = new Start(known, new PageFile(START, Pack.zip(page.getBytes(StandardCharsets.UTF_8)), false));
            this.last = now;
        }
        return now.file;
    }

    /** A number for all scripts that the page can ever load, found by following their names. */
    private static @NotNull String versionOf(@NotNull String start) throws IOException {
        Map<String, byte[]> found = new TreeMap<>();
        Deque<String> texts = new ArrayDeque<>();
        texts.add(start);
        while (!texts.isEmpty()) {
            Matcher names = SCRIPT.matcher(texts.remove());
            while (names.find()) {
                String name = "/" + names.group(2);
                if (!found.containsKey(name)) {
                    byte[] content = read(name);
                    if (content == null) {
                        throw new IOException("The page has no file " + name);
                    }
                    found.put(name, content);
                    texts.add(new String(content, StandardCharsets.UTF_8));
                }
            }
        }
        CRC32C sum = new CRC32C();
        found.forEach((name, content) -> {
            sum.update(name.getBytes(StandardCharsets.UTF_8));
            sum.update(content);
        });
        return Long.toHexString(sum.getValue());
    }

    /** The file at this address, or null. */
    @Nullable PageFile find(@NotNull String path) throws IOException {
        Matcher folder = FOLDER.matcher(path);
        String name = folder.matches() ? folder.group(2) : path;
        if (!NAME.matcher(name).matches()) {
            return null;
        }
        byte[] content = this.packed.get(name);
        if (content == null) {
            byte[] plain = read(name);
            if (plain == null) {
                return null;
            }
            content = Pack.zip(plain);
            this.packed.put(name, content);
        }
        return new PageFile(name, content, folder.matches() && folder.group(1).equals(this.version));
    }

    private static byte @Nullable [] read(@NotNull String name) throws IOException {
        try (InputStream in = PageFiles.class.getResourceAsStream("/web" + name)) {
            return in == null ? null : in.readAllBytes();
        }
    }
}

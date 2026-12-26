package com.minecraftcitiesnetwork.prettymap.store;

import org.jetbrains.annotations.NotNull;

/**
 * A file as it is given to a page.
 *
 * @param packed   its content, packed
 * @param isFixed  whether the same address will always stand for the same content, so that browsers may keep it for good
 * @param isBrotli whether it is packed with brotli, which the browser has to be told, and not with gzip
 */
public record MapFile(byte @NotNull [] packed, boolean isFixed, boolean isBrotli) {

    /** Packed with gzip, which the page unpacks by itself. */
    public MapFile(byte @NotNull [] packed, boolean isFixed) {
        this(packed, isFixed, false);
    }
}

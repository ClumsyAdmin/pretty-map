package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What pages ask about players. Where they are comes with the {@link LiveFeed}. Called from any thread. */
public interface People {

    /** Whether the map shows players at all. */
    boolean areShown();

    /** The PNG file of a face, or null when there is none with this key. */
    byte @Nullable [] face(@NotNull String key) throws IOException;
}

package com.minecraftcitiesnetwork.prettymap.store;

import com.aayushatharva.brotli4j.Brotli4jLoader;
import com.aayushatharva.brotli4j.encoder.Encoder;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Packs about a sixth smaller than gzip does. Browsers take it only over https. It needs a library that is not Java,
 * which some computers cannot load; everything goes on with gzip there.
 */
final class Brotli {

    private Brotli() {
    }

    /** Loads the library when somebody asks for the first time. */
    static boolean works() {
        return Library.WORKS;
    }

    static byte @NotNull [] zip(byte @NotNull [] content) throws IOException {
        return Encoder.compress(content, Effort.MOST);
    }

    private static final class Library {

        private static final boolean WORKS = load();

        private static boolean load() {
            Throwable trouble;
            try {
                trouble = Brotli4jLoader.getUnavailabilityCause();
            } catch (LinkageError error) {
                trouble = error;
            }
            if (trouble != null) {
                Logger.getLogger("PrettyMap").log(Level.INFO, "Brotli does not work on this computer, so the files of the "
                        + "map stay a little larger. Everything else is the same. ({0})", trouble.toString());
            }
            return trouble == null;
        }
    }

    /** Apart, since it cannot be made without the library. */
    private static final class Effort {

        /** One more would save another three percent, and take four times as long. */
        private static final Encoder.Parameters MOST = new Encoder.Parameters().setQuality(10);
    }
}

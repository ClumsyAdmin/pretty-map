package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * How a world looks when somebody opens it.
 *
 * @param x      the place in the middle of the window. Null for the middle of the world
 * @param blocks how many blocks fit across the shorter side of the window. 0 for the whole world
 */
@ConfigSerializable
public record StartSettings(
        @Setting("x") @Nullable Integer x,
        @Setting("z") @Nullable Integer z,
        @Setting("blocks") int blocks,
        @Setting("view") @Nullable String view
) {

    /** What stands there when nothing is said: all of the world, from straight above. */
    public static final StartSettings WHOLE_WORLD = new StartSettings(null, null, 0, null);

    public StartSettings {
        blocks = Math.max(0, blocks);
        view = view == null ? "flat" : view.strip().toLowerCase(Locale.ROOT);
    }

    /** How far the camera leans, in degrees. The same as with the buttons of the page. */
    public int pitch() {
        return switch (this.view) {
            case "angled" -> 48;
            case "3d" -> 72;
            default -> 0;
        };
    }

    /** x, z, blocks and pitch, as the page takes them. */
    public int @NotNull [] numbers(@NotNull WorldSettings world) {
        return new int[] {this.x == null ? world.middleX() : this.x, this.z == null ? world.middleZ() : this.z,
                this.blocks == 0 ? 2 * Math.max(world.radius(), world.radiusZ()) : this.blocks, pitch()};
    }
}

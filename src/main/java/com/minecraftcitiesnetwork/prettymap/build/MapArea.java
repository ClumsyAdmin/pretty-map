package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;

/**
 * The round piece of a world that is on the map.
 *
 * @param seaLevel the height of the first block above the sea
 */
public record MapArea(int middleX, int middleZ, int radius, int seaLevel) {

    public int west() {
        return Math.floorDiv(this.middleX - this.radius, GroundMap.STEP) * GroundMap.STEP;
    }

    public int north() {
        return Math.floorDiv(this.middleZ - this.radius, GroundMap.STEP) * GroundMap.STEP;
    }

    /** How many steps of {@link GroundMap#STEP} blocks the map is wide and long. */
    public int steps() {
        int east = Math.floorDiv(this.middleX + this.radius, GroundMap.STEP) * GroundMap.STEP;
        int south = Math.floorDiv(this.middleZ + this.radius, GroundMap.STEP) * GroundMap.STEP;
        return Math.max(east - west(), south - north()) / GroundMap.STEP + 1;
    }

    /** How many spots of 8 x 8 blocks the map is wide and long. */
    public int size() {
        return steps() * GroundMap.STEP / Patch.Ground.SPOT;
    }

    /** Whether any of the patch lies in the circle. */
    public boolean holds(int patchX, int patchZ) {
        return distance(patchX, patchZ) < this.radius;
    }

    /** Whether any patch in the circle looks at the chunk. */
    public boolean mayShow(int chunkX, int chunkZ) {
        double reach = this.radius + 2.0 * Patch.SIZE;
        return Math.hypot(chunkX * 16 - this.middleX, chunkZ * 16 - this.middleZ) < reach;
    }

    double distance(int patchX, int patchZ) {
        return Math.hypot(away(patchX * Patch.SIZE, this.middleX), away(patchZ * Patch.SIZE, this.middleZ));
    }

    private static int away(int from, int middle) {
        return Math.max(0, Math.max(from - middle, middle - from - Patch.SIZE));
    }
}

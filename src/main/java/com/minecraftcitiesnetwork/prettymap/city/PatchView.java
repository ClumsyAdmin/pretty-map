package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/**
 * What can be seen of a patch and its surroundings, as it was last drawn. With it a change costs only as much as the
 * place it is in, and without it the whole patch has to be worked out again.
 */
public final class PatchView {

    final int patchX;
    final int patchZ;
    final WorldKind kind;
    /** Every block, with those that are never seen marked as hidden. */
    final Columns blocks = new Columns(PatchBuilder.WIDE);
    /** The same in cells of 2 and of 4 blocks. */
    Columns cells2 = new Columns(PatchBuilder.WIDE / 2);
    Columns cells4 = new Columns(PatchBuilder.WIDE / 4);
    /** Cells of 2 and 4 blocks start at this layer. */
    int bottom = Columns.NOTHING;

    public PatchView(int patchX, int patchZ, @NotNull WorldKind kind) {
        this.patchX = patchX;
        this.patchZ = patchZ;
        this.kind = kind;
    }

    /** About how much memory it takes. */
    public int bytes() {
        return this.blocks.bytes() + this.cells2.bytes() + this.cells4.bytes();
    }
}

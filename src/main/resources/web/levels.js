// The levels of the map, from real blocks to the whole city. docs/map-format.md describes them.

/** Real blocks. Their files are those of level 0, where cells would be as large as blocks. */
export const BLOCKS = -1;
/** Levels up to this one are made of cells, coarser ones of columns. */
export const LAST_CELLS = 2;
/** The rough city: loaded first everywhere, it stands in for finer levels until they are here. */
export const ROUGH = 3;
export const COARSEST = 6;
/** Not a level: the files of what stands on the real blocks lie beside those of the levels. */
export const PROPS = 7;
/** Neither are these: what level 2 and 3 wear on top. The next ones are for level 4 to 6. */
export const PICTURES = 8, LAST_PICTURES = 11;
/** Nothing in the world is higher than this many blocks. */
export const TALLEST = 384;

/** How many cells or columns wide a piece is. */
export const SIZE_OF_PIECE = 64;
/** How many blocks wide a piece is. */
export const widthOf = level => SIZE_OF_PIECE * 2 ** Math.max(level, 0);
/** The level of the four pieces that cover one of this level. */
export const finerThan = level => level === 1 ? BLOCKS : level - 1;
export const nameOf = (level, x, z) => `${level}/${x}_${z}`;

/** The names of all coarser pieces that cover this one. */
export function namesAbove(level, x, z) {
	const names = [], finest = Math.max(level, 0);
	for (let coarser = finest + 1; coarser <= COARSEST; coarser++) {
		names.push(nameOf(coarser, x >> coarser - finest, z >> coarser - finest));
	}
	return names;
}

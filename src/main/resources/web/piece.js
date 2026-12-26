// Reads the pieces of the map. docs/map-format.md describes them.

/** Cells along each side of a piece. */
export const SIZE = 64;
/** With one more on each side: what the neighbouring pieces hold there. */
export const WIDE = SIZE + 2;
export const COLUMNS = WIDE * WIDE;
/** Colours along each side of what a piece of cells wears on top. */
export const SKIN = 128;

export const AIR = 0;
/** The air of rooms, which is seen only through glass. */
export const ROOM = 65534;
/** Never seen from outside. */
export const HIDDEN = 65535;

/**
 * Returns every cell of a piece of level 0 to 2, column by column, each from the bottom up. And the runs of equal cells:
 * three numbers each, the first cell, the one after the last, and the kind. Most cells are air, which has none.
 */
export function readCells(bytes) {
	let at = 6;
	// First the low bytes of all numbers, then the high bytes
	const numbers = count => {
		const out = new Uint16Array(count);
		for (let i = 0; i < count; i++) out[i] = bytes[at + i] | bytes[at + count + i] << 8;
		at += 2 * count;
		return out;
	};
	const lowest = bytes[0] | bytes[1] << 8;
	const height = bytes[2] | bytes[3] << 8;
	const kinds = numbers(bytes[4] | bytes[5] << 8);
	const runs = numbers(COLUMNS);
	let all = 0;
	for (let i = 0; i < COLUMNS; i++) all += runs[i];
	const lengths = numbers(all - COLUMNS);
	const places = numbers(all);

	const cells = new Uint16Array(COLUMNS * height); // starts as air
	const filled = new Uint32Array(all * 3);
	let used = 0;
	for (let column = 0, length = 0, place = 0; column < COLUMNS; column++) {
		let from = column * height;
		const end = from + height;
		for (let left = runs[column]; left > 0; left--) {
			// The last run fills what is left of the column
			const to = left === 1 ? end : from + lengths[length++];
			const kind = kinds[places[place++]];
			if (kind !== AIR) {
				for (let i = from; i < to; i++) cells[i] = kind;
				filled[used++] = from;
				filled[used++] = to;
				filled[used++] = kind;
			}
			from = to;
		}
	}
	return { lowest, height, cells, filled: filled.subarray(0, used), end: at };
}

/**
 * Returns the colours of the tops of a piece of level 1 or 2, west to east and then north to south, as the graphics chip
 * takes them: five bits each of red, green and blue, and a last one that is 0 where there is nothing. `from` is where the
 * cells end. Null when the piece is from before there were any.
 */
export function readSkin(bytes, from) {
	if (from >= bytes.length) return null;
	const count = bytes[from] | bytes[from + 1] << 8, colours = new Uint16Array(count), spots = SKIN * SKIN;
	for (let i = 0, at = from + 2; i < count; i++) {
		const colour = bytes[at + i] | bytes[at + count + i] << 8;
		colours[i] = colour && (colour - 1 << 1 | 1);
	}
	const skin = new Uint16Array(spots), at = from + 2 + 2 * count, isLong = count > 256;
	for (let i = 0; i < spots; i++) skin[i] = colours[bytes[at + i] | (isLong ? bytes[at + spots + i] << 8 : 0)];
	return skin;
}

/**
 * Returns the heights and colours of a piece of level 3 to 6, west to east and then north to south. And what floats above
 * them: lists of where that is, how high it ends and begins, and its colour.
 */
export function readGround(bytes) {
	const list = i => bytes.subarray(i * COLUMNS, (i + 1) * COLUMNS);
	const heights = new Uint16Array(COLUMNS);
	for (let i = 0; i < COLUMNS; i++) heights[i] = bytes[i] | bytes[COLUMNS + i] << 8;
	const from = 5 * COLUMNS, count = (bytes.length - from) / 9 | 0, part = i => bytes.subarray(from + i * count, from + (i + 1) * count);
	const pairs = i => part(i).length ? Uint16Array.from(part(i), (low, k) => low | part(i + 1)[k] << 8) : new Uint16Array(0);
	const floating = { cells: pairs(0), tops: pairs(2), bottoms: pairs(4), red: part(6), green: part(7), blue: part(8) };
	return { heights, red: list(2), green: list(3), blue: list(4), floating };
}

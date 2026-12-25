// What all three kinds of mesh have in common. A face is two numbers, which the shaders in view.js take apart again.
import { COLUMNS, SIZE, WIDE } from './piece.js';

// The six sides: west, east, down, up, north, south
export const WEST = 0, EAST = 1, DOWN = 2, UP = 3, NORTH = 4, SOUTH = 5;
export const SIDE_X = [-1, 1, 0, 0, 0, 0];
export const SIDE_Y = [0, 0, -1, 1, 0, 0];
export const SIDE_Z = [0, 0, 0, 0, -1, 1];

/** A face can stretch over this many cells: its size has five bits. */
export const LONGEST = 32;

/** Faces, two numbers each, in an array that grows. */
export class FaceList {
	constructor(room = 1 << 12) {
		this.numbers = new Uint32Array(room);
		this.length = 0;
	}

	add(first, second) {
		if (this.length + 2 > this.numbers.length) {
			const bigger = new Uint32Array(this.numbers.length * 2);
			bigger.set(this.numbers);
			this.numbers = bigger;
		}
		this.numbers[this.length++] = first;
		this.numbers[this.length++] = second;
	}

	used() {
		return this.numbers.subarray(0, this.length);
	}
}

/** Puts lists behind each other. `parts` says how many faces each has. */
export function join(lists) {
	const all = new Uint32Array(lists.reduce((sum, list) => sum + list.length, 0));
	let from = 0;
	for (const list of lists) {
		all.set(list.used(), from);
		from += list.length;
	}
	return { faces: all, parts: lists.map(list => list.length / 2) };
}

/**
 * Cells that throw shade, with an empty layer around them and a full one below, so that looking at neighbours needs no
 * checks. In here, a step up is 1, a step east `PADDED_STEP(height)`, and a step south 68 of those.
 */
const PADDED = WIDE + 2;
export class ShadeBox {
	constructor(cells, height, throwsShade) {
		this.high = height + 2;
		this.steps = [this.high, 1, PADDED * this.high];
		this.full = new Uint8Array(PADDED * PADDED * this.high);
		for (let z = 0; z < WIDE; z++) {
			for (let x = 0; x < WIDE; x++) {
				const from = (z * WIDE + x) * height;
				const to = this.at(x, -1, z);
				this.full[to] = 1;
				for (let y = 0; y < height; y++) this.full[to + 1 + y] = throwsShade[cells[from + y]];
			}
		}
	}

	at(x, y, z) {
		return ((z + 1) * PADDED + x + 1) * this.high + y + 1;
	}

	/**
	 * How open the four corners of a face are, two bits each from 0 (deep in a corner) to 3.
	 * `along` and `up` are the steps from one corner of the face to the next.
	 */
	corners(at, along, up) {
		const full = this.full;
		const left = full[at - along], right = full[at + along], below = full[at - up], above = full[at + up];
		return 3 - (left + below + (left & below ? 1 : full[at - along - up]))
			| 3 - (right + below + (right & below ? 1 : full[at + along - up])) << 2
			| 3 - (left + above + (left & above ? 1 : full[at - along + up])) << 4
			| 3 - (right + above + (right & above ? 1 : full[at + along + up])) << 6;
	}
}

/** Whether all four corners are equally open. Only such faces may be joined, or the shade would stretch. */
export const isEven = corners => corners === 255 || corners === 170 || corners === 85 || corners === 0;

// Looks up to six columns past the edge of a piece end at its last column
const REACH = 6;
const CLAMPED = Int32Array.from({ length: WIDE + 2 * REACH + 2 }, (_, i) => Math.min(WIDE - 1, Math.max(0, i - REACH)));

/** Knows the highest cell of each column, and so how much sky a place sees. */
export class Skyline {
	constructor(cells, height, throwsShade) {
		this.tops = new Int16Array(COLUMNS).fill(-1);
		for (let column = 0; column < COLUMNS; column++) {
			for (let y = height - 1; y >= 0; y--) {
				if (throwsShade[cells[column * height + y]]) {
					this.tops[column] = y;
					break;
				}
			}
		}
	}

	isOpen(x, z, y) {
		return this.tops[CLAMPED[z + REACH] * WIDE + CLAMPED[x + REACH]] < y ? 1 : 0;
	}

	/** From 0 (dark) to 6 (open). Looks at the place itself and `reach` cells to each side of it. */
	light(x, y, z, reach) {
		return this.isOpen(x, z, y) * 2 + this.isOpen(x - reach, z, y) + this.isOpen(x + reach, z, y)
			+ this.isOpen(x, z - reach, y) + this.isOpen(x, z + reach, y);
	}
}

/** Whether a face looks out over the edge of its piece. */
export const isOnEdge = (side, x, z) => side === WEST && x === 1 || side === EAST && x === SIZE
	|| side === NORTH && z === 1 || side === SOUTH && z === SIZE;

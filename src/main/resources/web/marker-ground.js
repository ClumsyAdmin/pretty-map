// Lays a flat area on the ground: cuts it into small parts, and lifts each corner to the height there.
import { BLOCK_BITS } from './heights.js';

/** The page knows one height for so many blocks. */
const SPOT = 8;
/** Above the ground, as heights are only known roughly. */
const LIFT = 1.5;

/**
 * @param parts corners, the order in which they make triangles, and pieces of line, as marker-shapes.js makes them
 * @param radius how far from the middle there is ground. Lines farther out stay whole, as they may be endless
 */
export function cutForGround({ corners, order, lines }, radius) {
	const cutter = new Cutter(corners);
	for (let i = 0; i < order.length; i += 3) cutter.cut(order[i], order[i + 1], order[i + 2]);
	return { corners: cutter.corners, order: cutter.order, lines: lines.flatMap(line => split(line, radius)) };
}

/** Lifts what was cut to the ground. */
export function layOnGround({ corners, order, lines }, groundAt) {
	const lift = ([x, , z]) => [x, between(groundAt, x, z) + LIFT, z];
	return { corners: corners.map(lift), order, lines: lines.map(ends => ends.map(lift)) };
}

/**
 * Where heights have to be known for that: one block in each place whose heights come together.
 *
 * @param middle from where the parts are counted
 */
export function blocksUnder({ corners, lines }, [middleX, middleZ]) {
	const blocks = new Map();
	const note = (x, z) => {
		const block = [x + middleX, z + middleZ];
		blocks.set((block[0] >> BLOCK_BITS) * 2 ** 20 + (block[1] >> BLOCK_BITS), block);
		return 0;
	};
	for (const [x, , z] of corners) between(note, x, z);
	for (const ends of lines) for (const [x, , z] of ends) between(note, x, z);
	return [...blocks.values()];
}

/**
 * The same for the area inside a ring, without cutting it first. Null when it is too large for that: it could touch many
 * places that it does not lie in.
 */
export function blocksAround(ring) {
	let west = Infinity, east = -Infinity, north = Infinity, south = -Infinity;
	for (let i = 0; i < ring.length; i += 2) {
		west = Math.min(west, ring[i]);
		east = Math.max(east, ring[i]);
		north = Math.min(north, ring[i + 1]);
		south = Math.max(south, ring[i + 1]);
	}
	if (Math.max(east - west, south - north) + 2 * SPOT >= 1 << BLOCK_BITS) return null;
	return [west - SPOT, east + SPOT].flatMap(x => [[x, north - SPOT], [x, south + SPOT]]);
}

const lengthOf = (a, b) => Math.hypot(a[0] - b[0], a[2] - b[2]);
const halfway = (a, b) => [(a[0] + b[0]) / 2, 0, (a[2] + b[2]) / 2];

/** Halves the longest side of triangles until all are short. Those side by side share the corners between them. */
class Cutter {
	order = [];
	/** The corner halfway between two others, by the numbers of both. */
	#halves = new Map();

	constructor(corners) {
		this.corners = [...corners];
	}

	cut(a, b, c) {
		const [placeA, placeB, placeC] = [a, b, c].map(i => this.corners[i]);
		const ab = lengthOf(placeA, placeB), bc = lengthOf(placeB, placeC), ca = lengthOf(placeC, placeA);
		const longest = Math.max(ab, bc, ca);
		if (longest <= SPOT) return void this.order.push(a, b, c);
		// The first side comes first: with two longest sides the triangle would be turned round forever
		if (longest !== ab) return longest === bc ? this.cut(b, c, a) : this.cut(c, a, b);
		const middle = this.#half(a, b);
		this.cut(a, middle, c);
		this.cut(middle, b, c);
	}

	#half(a, b) {
		const key = Math.min(a, b) * 2 ** 26 + Math.max(a, b);
		let half = this.#halves.get(key);
		if (half === undefined) {
			half = this.corners.push(halfway(this.corners[a], this.corners[b])) - 1;
			this.#halves.set(key, half);
		}
		return half;
	}
}

function split([a, b], radius) {
	const isOutside = i => Math.min(a[i], b[i]) > radius || Math.max(a[i], b[i]) < -radius;
	if (lengthOf(a, b) <= SPOT || isOutside(0) || isOutside(2)) return [[a, b]];
	const middle = halfway(a, b);
	return [...split([a, middle], radius), ...split([middle, b], radius)];
}

/** The height at a place, from the four known around it, so that there are no steps. */
function between(groundAt, x, z) {
	const place = v => Math.floor(v / SPOT - .5) * SPOT + SPOT / 2;
	const west = place(x), north = place(z), right = (x - west) / SPOT, down = (z - north) / SPOT;
	const across = at => groundAt(west, at) * (1 - right) + groundAt(west + SPOT, at) * right;
	return across(north) * (1 - down) + across(north + SPOT) * down;
}

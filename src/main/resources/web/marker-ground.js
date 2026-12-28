// Lays a flat area on the ground: cuts it into small parts, and lifts each corner to the height there.
import { BLOCK_BITS, BOTTOM, GROUND, ROOFS } from './heights.js';

/** The page knows one height for so many blocks. */
const SPOT = 8;
/** Above the ground, as heights are only known roughly. */
const LIFT = 1.5;
/**
 * How markers lie on land. It rises at most `steepest` blocks from one spot to the next, and what rises more is a house or a
 * tree. It lies at most `most` blocks above GROUND, and at most `trust` times as much as the ground nearby goes up and
 * down. They would show it badly when they climbed a house, but not when they cut through a peak.
 */
const FOR_MARKERS = { steepest: 4, most: 16, trust: 2 };
/** Whoever is told a height wants that of the peak as well: with the numbers above, half of all bare rock came out 18 blocks too low. */
const FOR_PEOPLE = { steepest: 12, most: Infinity, trust: 1 };
/** So many spots around are looked at for that. */
const REACH = 4;
/** The spots around, the nearest first: how far away they are to the east and to the south, and how many spots that is. */
const AROUND = Array.from({ length: (2 * REACH + 1) ** 2 }, (_, i) => [i % (2 * REACH + 1) - REACH, (i / (2 * REACH + 1) | 0) - REACH])
	.map(([x, z]) => [x * SPOT, z * SPOT, Math.hypot(x, z)])
	.filter(([, , away]) => away > 0 && away <= REACH)
	.sort((a, b) => a[2] - b[2]);
/** Where the ground goes up and down by no more than this it is flat, and GROUND is right. Whatever is higher was built. */
const FLAT = 4;
/** The spots around that are looked at for that. */
const BESIDE = AROUND.filter(([x, z]) => Math.max(Math.abs(x), Math.abs(z)) <= 3 * SPOT);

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
 * Tells how high the land is at a block. GROUND alone lies deep inside a hill, as it is about the lowest place around, and
 * ROOFS lie on houses and trees. So where the ground goes up and down, this is the highest that land can be without rising
 * too steeply from anything near.
 *
 * @param rules what counts as land, as FOR_MARKERS says
 */
export function landOf(heights, { steepest, most, trust } = FOR_MARKERS) {
	const known = new Map();
	/** How far land may lie above GROUND. */
	const mostAbove = (x, z, ground) => {
		let lowest = ground, highest = ground;
		for (const [right, down] of BESIDE) {
			const near = heights.at(x + right, z + down, GROUND);
			if (near <= BOTTOM) continue;
			lowest = Math.min(lowest, near);
			highest = Math.max(highest, near);
		}
		return Math.min(most, Math.max(0, highest - lowest - FLAT) * trust);
	};
	const find = (x, z) => {
		const ground = heights.at(x, z, GROUND);
		let land = heights.at(x, z, ROOFS);
		if (land <= ground) return ground;
		// At the edge of the map the lowest place around is nothing at all
		if (ground > BOTTOM) land = Math.min(land, ground + mostAbove(x, z, ground));
		for (const [right, down, away] of AROUND) {
			if (land <= ground) return ground;
			const near = heights.at(x + right, z + down, ROOFS);
			if (near > BOTTOM) land = Math.min(land, near + away * steepest);
		}
		return Math.max(land, ground);
	};
	return (x, z) => {
		const spot = Math.floor(x / SPOT) * 2 ** 24 + Math.floor(z / SPOT);
		if (!known.has(spot)) known.set(spot, find(x, z));
		return known.get(spot);
	};
}

/** The same for telling people how high it is: closer to it on mountains. Lower where the heights are not here yet. */
export const steepLandOf = heights => landOf({ at: (...place) => heights.atLeast(...place) }, FOR_PEOPLE);

/** The same without steps. Where there is no land it has the height `none`. */
export function smoothLandOf(heights, none) {
	const land = steepLandOf(heights), orNone = (x, z) => {
		const height = land(x, z);
		return height > BOTTOM ? height : none;
	};
	return (x, z) => between(orNone, x, z);
}

/**
 * Whether a place with this height lies inside that land. Mostly that is clear without working the land out, as it never lies below
 * GROUND or above ROOFS.
 */
export function insideLandOf(heights, none) {
	const land = smoothLandOf(heights, none);
	return (x, height, z) => {
		const west = spotBefore(x), north = spotBefore(z);
		let isAbove = true, isBelow = true;
		for (let i = 0; i < 4; i++) {
			const east = west + (i & 1) * SPOT, south = north + (i >> 1) * SPOT;
			const ground = heights.atLeast(east, south, GROUND), roofs = heights.atLeast(east, south, ROOFS);
			// At the edge of the map land may lie anywhere below its roofs, or there is none
			const lowest = ground > BOTTOM ? ground : roofs > BOTTOM ? BOTTOM : none;
			isAbove &&= height >= Math.max(ground, roofs, ground > BOTTOM ? BOTTOM : none);
			isBelow &&= height < lowest;
		}
		return isAbove ? false : isBelow || height < land(x, z);
	};
}

/** Where heights have to be known for the land at a block, and between it and the next. */
export function blocksBeside(x, z) {
	const edge = (REACH + 1) * SPOT;
	return [x - edge, x + edge].flatMap(x => [[x, z - edge], [x, z + edge]]);
}

/**
 * Where heights have to be known for that: one block in each place whose heights come together.
 *
 * @param middle from where the parts are counted
 */
export function blocksUnder({ corners, lines }, [middleX, middleZ]) {
	const blocks = new Map();
	const note = (x, z) => {
		for (const right of [-REACH * SPOT, REACH * SPOT]) {
			for (const down of [-REACH * SPOT, REACH * SPOT]) {
				const block = [x + middleX + right, z + middleZ + down];
				blocks.set((block[0] >> BLOCK_BITS) * 2 ** 20 + (block[1] >> BLOCK_BITS), block);
			}
		}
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
	const edge = (1 + REACH) * SPOT;
	if (Math.max(east - west, south - north) + 2 * edge >= 1 << BLOCK_BITS) return null;
	return [west - edge, east + edge].flatMap(x => [[x, north - edge], [x, south + edge]]);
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
/** The middle of the last spot that begins before a place. */
const spotBefore = at => Math.floor(at / SPOT - .5) * SPOT + SPOT / 2;

export function between(groundAt, x, z) {
	const west = spotBefore(x), north = spotBefore(z), right = (x - west) / SPOT, down = (z - north) / SPOT;
	const across = at => groundAt(west, at) * (1 - right) + groundAt(west + SPOT, at) * right;
	return across(north) * (1 - down) + across(north + SPOT) * down;
}

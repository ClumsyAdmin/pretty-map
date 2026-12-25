// What the mesh has to know about every kind of block, worked out once from shapes.json.gz.
import { HIDDEN } from './piece.js';

/*
 * Everything comes in columns; docs/map-format.md names them. A quad has 19 numbers: [0-2] its first corner, [3-5] the
 * edge along, [6-8] the edge up, [9-10] where the picture starts, [11-12] and [13-14] how the picture runs along both
 * edges, [15] the picture, [16] the tint, [17] the side its shade is taken from, [18] bits: 1 an overlay, 2 glass,
 * 4 without any gap.
 */
const BITS = 18, GLASS = 2, NO_GAPS = 4;
const CLOSE = .002;
/** Faces that point in no direction of the compass. */
export const SLANTED = 6;

/** How a face lies in its block: its side in the lowest three bits, and then these. */
export const SIDE = 7;
/** It lies against the next block. */
export const FLUSH = 8;
/** It covers that whole side, so its corners can lie in shade. */
export const COVERS = 16;
/** Water and coloured glass, drawn after everything else. */
export const CLEAR = 32;

export class BlockShapes {
	#bits;

	constructor({ quads, faces, faceQuads, facePlaces, solid, joins, fluid }) {
		/** The faces of a kind of block are those from firstFace[kind] up to firstFace[kind + 1]. */
		this.firstFace = new Uint32Array(faces.length + 1);
		faces.forEach((count, kind) => {
			this.firstFace[kind + 1] = this.firstFace[kind] + count;
		});
		this.facePlaces = Uint8Array.from(facePlaces);
		let quad = 0;
		this.faceQuads = Uint16Array.from(faceQuads, step => quad += step);

		this.isOpaque = new Uint8Array(65536);
		this.isFluid = new Uint8Array(65536);
		this.joinsItself = new Uint8Array(65536);
		this.throwsShade = new Uint8Array(65536);
		this.isOpaque[HIDDEN] = 1;
		faces.forEach((count, kind) => {
			const own = this.facePlaces.subarray(this.firstFace[kind], this.firstFace[kind + 1]);
			this.isOpaque[kind] = solid[kind];
			this.isFluid[kind] = fluid[kind] && own.some(place => place & CLEAR) ? 1 : 0;
			this.joinsItself[kind] = joins[kind];
			this.throwsShade[kind] = solid[kind] || joins[kind] ? 1 : 0;
		});

		const count = quads[0].length;
		this.#bits = quads[BITS];
		/** Along which axis both edges run, and which way. */
		this.alongAxis = new Uint8Array(count);
		this.alongWay = new Int8Array(count);
		this.upAxis = new Uint8Array(count);
		this.upWay = new Int8Array(count);
		/** Bit 1: may be joined with the next one along; bit 2: with the next one up. */
		this.joins = new Uint8Array(count);
		this.isSmall = new Uint8Array(count);
		this.facing = new Uint8Array(count);
		/** The rectangle it covers on its side; undefined when it is slanted. */
		this.rectangles = new Array(count);
		for (let i = 0; i < count; i++) this.#lookAt(quads.map(column => column[i]), i);
		this.known = new PairCache();
	}

	#lookAt(quad, i) {
		const along = edge(quad, 3, 11), up = edge(quad, 6, 13);
		this.alongAxis[i] = along.axis;
		this.alongWay[i] = along.way;
		this.upAxis[i] = up.axis;
		this.upWay[i] = up.way;
		this.joins[i] = (along.isWhole ? 1 : 0) | (up.isWhole ? 2 : 0);
		this.isSmall[i] = Math.min(along.length, up.length) <= .19 || along.length * up.length < .06 ? 1 : 0;
		this.facing[i] = facing(quad);
		if (this.facing[i] !== SLANTED && along.way && up.way) {
			this.rectangles[i] = [0, 1, 2].filter(axis => axis !== this.facing[i] >> 1).flatMap(axis => {
				const start = quad[axis], end = start + quad[3 + axis] + quad[6 + axis];
				return [Math.min(start, end), Math.max(start, end)];
			});
		}
	}

	/** Whether a face that lies on the edge of its block is wholly behind a face of the next block. */
	hides(quad, side, next) {
		return this.known.get(quad, next, () => this.#hides(quad, side, next));
	}

	#hides(quad, side, next) {
		const mine = this.rectangles[quad];
		if (!mine) return false;
		for (let i = this.firstFace[next]; i < this.firstFace[next + 1]; i++) {
			const other = this.faceQuads[i], its = this.rectangles[other];
			if (!its || !(this.facePlaces[i] & FLUSH) || (this.facePlaces[i] & SIDE) !== (side ^ 1)) continue;
			const bits = this.#bits[other];
			if (!(bits & NO_GAPS) && !(bits & GLASS && this.#bits[quad] & GLASS)) continue;
			if (its[0] <= mine[0] + CLOSE && its[1] >= mine[1] - CLOSE
				&& its[2] <= mine[2] + CLOSE && its[3] >= mine[3] - CLOSE) return true;
		}
		return false;
	}
}

function edge(quad, from, picture) {
	const e = quad.slice(from, from + 3);
	const axis = e.findIndex(c => Math.abs(c) > .01), length = Math.hypot(...e);
	if (axis < 0 || Math.abs(Math.abs(e[axis]) - length) > .001) return { axis: 0, way: 0, isWhole: false, length };
	const du = Math.abs(quad[picture] - quad[9]), dv = Math.abs(quad[picture + 1] - quad[10]);
	const isOne = d => Math.abs(d - 1) < CLOSE;
	const showsWholePicture = isOne(du) && dv < CLOSE || isOne(dv) && du < CLOSE;
	return { axis, way: Math.sign(e[axis]), isWhole: isOne(length) && showsWholePicture, length };
}

function facing(quad) {
	const [ax, ay, az] = quad.slice(3, 6), [bx, by, bz] = quad.slice(6, 9);
	const normal = [ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx], length = Math.hypot(...normal);
	const axis = normal.findIndex(c => Math.abs(c) > .999 * length);
	return axis < 0 ? SLANTED : axis * 2 + (normal[axis] > 0 ? 1 : 0);
}

/** Remembers yes or no for pairs of numbers, without making an object for each: this is asked for every face. */
class PairCache {
	static #SIZE = 1 << 18;
	#first = new Int32Array(PairCache.#SIZE).fill(-1);
	#second = new Int32Array(PairCache.#SIZE);
	#answers = new Uint8Array(PairCache.#SIZE);
	#count = 0;

	get(first, second, find) {
		let at = (Math.imul(first, 40503) ^ Math.imul(second, 30011)) & PairCache.#SIZE - 1;
		while (this.#first[at] !== -1) {
			if (this.#first[at] === first && this.#second[at] === second) return this.#answers[at];
			at = at + 1 & PairCache.#SIZE - 1;
		}
		const answer = find() ? 1 : 0;
		if (this.#count > PairCache.#SIZE * .7) {
			this.#first.fill(-1);
			this.#count = 0;
			return answer;
		}
		this.#first[at] = first;
		this.#second[at] = second;
		this.#answers[at] = answer;
		this.#count++;
		return answer;
	}
}

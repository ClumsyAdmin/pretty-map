// Decides which pieces make up the picture: fine ones nearby, coarser ones the farther away.
import { BLOCKS, COARSEST, widthOf } from './pieces.js';
import { touch } from './redraw.js';

/** A piece is split into four finer ones when it is nearer than this many times its width. */
const SPLIT = 4;
/** Real blocks reach a little farther than the next step would. */
const BLOCKS_REACH = 1.6;
/** What was drawn finely a moment ago stays so until it is this much farther away, so that nothing flips back and forth. */
const STAY = 1.2;
const TALLEST = 384;
/** Roofs lie about this high: height above them counts as distance. */
const ROOFS = 150;
/** Pieces that are only loaded ahead come after everything in the picture. */
const LATER = 1e5;
const FADE_MS = 220;

const place = piece => {
	const width = widthOf(piece.level);
	return [piece.x * width, piece.z * width, width];
};

export class Chooser {
	#pieces;
	#camera;
	#roots;
	#fineSince = new Map();

	constructor(pieces, camera, city) {
		this.#pieces = pieces;
		this.#camera = camera;
		this.findRoots(city);
	}

	/** Has to be called when the city grew. */
	findRoots(city) {
		this.#roots = city.places(COARSEST);
	}

	/**
	 * Returns what to draw as { piece, distance, skip }. `skip` has one bit for each quarter that finer pieces cover.
	 * @param sharp how far real blocks reach, in pieces
	 */
	choose(sharp) {
		const chosen = [];
		for (const [x, z] of this.#roots) this.#visit(COARSEST, x, z, sharp, this.#camera.edges, false, chosen);
		return chosen;
	}

	/** Only sends for the pieces just outside the picture. */
	lookAhead(sharp) {
		for (const [x, z] of this.#roots) this.#visit(COARSEST, x, z, sharp, this.#camera.wideEdges, true, []);
	}

	/** Returns whether the whole place could be covered. If not, a coarser piece has to stand in. */
	#visit(level, x, z, sharp, edges, isAhead, chosen) {
		const { eye, d, reach } = this.#camera, width = widthOf(level);
		const fromX = x * width - eye[0], fromZ = z * width - eye[2];
		if (!this.#camera.sees(fromX, -eye[1], fromZ, width, TALLEST, edges)) return true;
		const distance = Math.hypot(Math.max(fromX, 0, -fromX - width), Math.max(0, eye[1] - ROOFS),
			Math.max(fromZ, 0, -fromZ - width)) * d / reach;
		const piece = this.#pieces.get(level, x, z, distance + level * 60 + (isAhead ? LATER : 0));
		const isHere = piece?.state === 'here';
		if (level === BLOCKS) {
			if (isHere) chosen.push({ piece, distance, skip: 0 });
			return isHere;
		}
		const limit = level === 1 ? 64 * sharp * BLOCKS_REACH : width * SPLIT;
		if (this.#isClose(`${level}/${x}_${z}`, distance, limit, isAhead)) {
			const before = chosen.length;
			let skip = 0;
			for (let i = 0; i < 4; i++) {
				const finer = level === 1 ? BLOCKS : level - 1, a = x * 2 + (i & 1), b = z * 2 + (i >> 1);
				if (!this.#pieces.has(finer, a, b) || this.#visit(finer, a, b, sharp, edges, isAhead, chosen)) skip |= 1 << i;
			}
			if (skip === 15) return true;
			if (isHere) {
				chosen.push({ piece, distance, skip });
				return true;
			}
			chosen.length = before;
		}
		if (isHere) chosen.push({ piece, distance, skip: 0 });
		return isHere;
	}

	#isClose(id, distance, limit, isAhead) {
		const { frame } = this.#pieces, wasFine = frame - (this.#fineSince.get(id) ?? -9) < 2;
		if (distance >= limit * (wasFine ? STAY : 1)) return false;
		if (!isAhead) this.#fineSince.set(id, frame);
		return true;
	}
}

/** Lets one version of a place fade into the other. */
export class Fader {
	#shown = new Map();
	#camera;

	constructor(camera) {
		this.#camera = camera;
	}

	/** Another world does not fade in from the last one. */
	clear() {
		this.#shown.clear();
	}

	/** Adds what is on its way out, and gives everything a `fade`: 0 to 1 for what comes, 0 to -1 for what goes. */
	blend(chosen, dt, frame) {
		const now = new Map(chosen.map(item => [`${item.piece.id}+${item.skip}`, item]));
		const leaving = this.#findLeaving(now);
		for (const [key, item] of now) {
			if (this.#shown.has(key)) continue;
			const own = place(item.piece);
			this.#shown.set(key, { item, isLeaving: false, done: leaving.some(other => overlaps(other, own)) ? 0 : 1 });
		}
		const all = [];
		for (const [key, entry] of this.#shown) {
			if (entry.done < 1) {
				entry.done = Math.min(1, entry.done + dt / FADE_MS);
				touch();
			}
			const { piece } = entry.item;
			if (entry.isLeaving && (entry.done >= 1 || !piece.solid && !piece.clear)) {
				this.#shown.delete(key);
				continue;
			}
			piece.used = frame;
			const fade = Math.max(.001, entry.done);
			all.push({ ...entry.item, fade: entry.isLeaving ? -fade : fade });
		}
		return all;
	}

	#findLeaving(now) {
		const { eye } = this.#camera, leaving = [];
		for (const [key, entry] of this.#shown) {
			const item = now.get(key);
			if (item) {
				entry.item = item;
				if (entry.isLeaving) {
					entry.isLeaving = false;
					entry.done = 1 - entry.done;
				}
			} else if (!entry.isLeaving) {
				const own = place(entry.item.piece);
				if (this.#camera.sees(own[0] - eye[0], -eye[1], own[1] - eye[2], own[2], TALLEST)) {
					entry.isLeaving = true;
					entry.done = entry.done < 1 ? 1 - entry.done : 0;
					leaving.push(own);
				} else {
					this.#shown.delete(key);
				}
			}
		}
		return leaving;
	}
}

const overlaps = (a, b) => a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[2] && b[1] < a[1] + a[2];

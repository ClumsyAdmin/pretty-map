// Curves the world into a ball when it is seen from far away. The ball rolls below the camera, so that the place in the
// middle of the picture is always on top. `globe` in map.json says how the land lies on it: `part` puts it around one point,
// with sea on all other sides, and `whole` wraps a map of a whole planet around it, west to east and pole to pole.
// The same is done for corners in shaders.js.

import { isShown } from './layers.js';

/** With `part` the ball has so many times the radius of the land: the smaller, the rounder. */
const SIZE = 1.25;
/** It begins to curve at this share of the farthest distance, and is a ball at the other. */
const FLAT_UNTIL = .2, ROUND_FROM = .72;
/** The same for a whole planet, as shares of its radius. While it curves it is torn open at the poles, so that happens close by. */
const PLANET_FLAT_UNTIL = .15, PLANET_ROUND_FROM = .7;
/** Flatter than this nobody sees it. */
const LEAST = 2e-6;
/** What lies on the ball fades away towards its edge between these two: how much it faces the eye. */
const HIDDEN = .03, SEEN = .2;

/** Whether any world may become a ball, so that others need not load anything for it. */
export const mayCurve = typeof known === 'undefined' || !known || known.about.worlds.some(({ globe }) => globe);

/** The radius of the ball that a world becomes. */
export function radiusOf({ globe, radius, half }) {
	if (globe !== 'whole') return radius * SIZE;
	const [wide, long] = half ?? [radius, radius];
	return Math.max(wide / Math.PI, long * 2 / Math.PI);
}

/** After so many blocks to the west or east one is back at the same place. 0 where the world has an end. */
export const wayAround = about => about.globe === 'whole' ? 2 * Math.PI * radiusOf(about) : 0;

/** Seen from farther away than this share of the farthest distance the camera leans less and less, or the ball would leave the window. */
const LEANS_UNTIL = .4, LEAST_LEAN = .3;

/** How much of its lean the camera keeps at its distance. */
export const leanAt = ({ d, farthest }, about) => isBall(about) ? 1 - (1 - LEAST_LEAN) * smooth(LEANS_UNTIL, 1, d / farthest) : 1;

const smooth = (from, to, value) => {
	const share = Math.min(1, Math.max(0, (value - from) / (to - from)));
	return share * share * (3 - 2 * share);
};

/** People who want no ball switch it off in the list of layers. */
export const GLOBE = { id: 'page:globe', name: 'Globe', shown: true, order: Infinity };
/** Whether a world becomes a ball from afar. */
export const isBall = about => Boolean(about.globe) && isShown(GLOBE);

export class Ball {
	/**
	 * @param base  the height of the sea. All heights count from the bottom of the world
	 * @param focus where the camera looks: x and z
	 * @param eye   where the camera is
	 */
	constructor(amount, about, base, focus, eye) {
		/** How round it is, from 0 to 1. */
		this.amount = amount;
		this.isWhole = about.globe === 'whole';
		this.curve = amount / radiusOf(about);
		this.radius = 1 / this.curve;
		this.centre = [focus[0] - eye[0], base - eye[1] - this.radius, focus[1] - eye[2]];
		const [middleX, middleZ] = about.middle;
		/** From where places are counted, relative to the eye on the flat map. */
		this.pole = [(this.isWhole ? focus[0] : middleX) - eye[0], base - eye[1], middleZ - eye[2]];
		this.roll = this.isWhole ? tipped((focus[1] - middleZ) * this.curve)
			: rolled(focus[0] - middleX, focus[1] - middleZ, this.curve);
		/** How much narrower the land is at the place in the middle than on the flat map. Not less, or the ball would whirl at the poles. */
		this.narrow = this.isWhole ? Math.max(.35, Math.cos((focus[1] - middleZ) * this.curve)) : 1;
	}

	static of(camera, about, base, eye) {
		if (!mayCurve || !isBall(about)) return null;
		const isWhole = about.globe === 'whole', share = camera.d / (isWhole ? radiusOf(about) : camera.farthest);
		const [flat, round] = isWhole ? [PLANET_FLAT_UNTIL, PLANET_ROUND_FROM] : [FLAT_UNTIL, ROUND_FROM];
		const amount = smooth(0, 1, Math.log(share / flat) / Math.log(round / flat));
		return amount / radiusOf(about) > LEAST ? new Ball(amount, about, base, [camera.x, camera.z], eye) : null;
	}

	/** Where a place of the flat map is. Both are relative to the eye. */
	bend(x, y, z) {
		const { pole, roll, centre, curve } = this, east = x - pole[0], south = z - pole[2], high = this.radius + y - pole[1];
		let a, b, c;
		if (this.isWhole) {
			const along = Math.cos(south * curve);
			[a, b, c] = [Math.sin(east * curve) * along, Math.cos(east * curve) * along, Math.sin(south * curve)];
		} else {
			const far = Math.hypot(east, south), share = far ? Math.sin(far * curve) / far : 0;
			[a, b, c] = [east * share, Math.cos(far * curve), south * share];
		}
		return [0, 1, 2].map(i => centre[i] + (roll[i] * a + roll[3 + i] * b + roll[6 + i] * c) * high);
	}

	/** Which x and z a ray from the eye meets, relative to the eye on the flat map. Null when it passes by. */
	meet(ray, lift) {
		const { centre, roll, pole, radius } = this, long = Math.hypot(...ray), along = ray.map(v => v / long), size = radius + lift;
		const middle = along[0] * centre[0] + along[1] * centre[1] + along[2] * centre[2];
		const inside = size * size - (centre[0] ** 2 + centre[1] ** 2 + centre[2] ** 2 - middle * middle);
		if (inside < 0) return null;
		const to = middle - Math.sqrt(inside), hit = along.map((v, i) => (v * to - centre[i]) / size);
		// Rolled back
		const [x, y, z] = [0, 1, 2].map(i => roll[i * 3] * hit[0] + roll[i * 3 + 1] * hit[1] + roll[i * 3 + 2] * hit[2]);
		if (this.isWhole) return [pole[0] + Math.atan2(x, y) * radius, pole[2] + Math.asin(Math.min(1, Math.max(-1, z))) * radius];
		const flat = Math.hypot(x, z), far = Math.atan2(flat, y) * radius;
		return [pole[0] + (flat ? x / flat * far : 0), pole[2] + (flat ? z / flat * far : 0)];
	}

	/** How well a place on the ball can be seen: 1 in the middle, and 0 where it is on the other side. */
	visibility([x, y, z]) {
		return smooth(HIDDEN, SEEN, this.#facing(x, y, z));
	}

	/** Whether nothing within `around` of a place can be seen, as the ball is before it. */
	hides(x, y, z, around) {
		const [a, b, c] = this.centre, eye = Math.hypot(a, b, c), far = Math.hypot(x - a, y - b, z - c);
		// How far around the ball the eye sees, how far away the place is on it, and how far it reaches itself
		const sight = Math.acos(Math.min(1, this.radius / eye)) + Math.acos(Math.min(1, this.radius / Math.max(this.radius, far + around)));
		const away = Math.acos(Math.max(-1, Math.min(1, -((x - a) * a + (y - b) * b + (z - c) * c) / eye / (far || 1))));
		return away > sight + Math.asin(Math.min(1, around / (far || 1)));
	}

	#facing(x, y, z) {
		const [a, b, c] = [x - this.centre[0], y - this.centre[1], z - this.centre[2]];
		return -(a * x + b * y + c * z) / Math.hypot(a, b, c) / Math.hypot(x, y, z);
	}
}

/** Turns the ball so that a place is on top, column by column. The land lies around the point that was on top before. */
function rolled(x, z, curve) {
	const far = Math.hypot(x, z), share = far ? Math.sin(far * curve) / far : 0, a = x * share, b = z * share;
	const c = Math.cos(far * curve), k = 1 / (1 + c);
	return [1 - a * a * k, a, -a * b * k, -a, c, -b, -a * b * k, b, 1 - b * b * k];
}

/** The same for a whole planet, on which north stays up. */
function tipped(angle) {
	const c = Math.cos(angle), s = Math.sin(angle);
	return [1, 0, 0, 0, c, -s, 0, s, c];
}

/** What the shaders have to know, by name. Everything is there when the world is flat as well. */
export const settingsOf = ball => ball ? { curve: ball.curve, isWhole: ball.isWhole ? 1 : 0, pole: ball.pole, centre: ball.centre, roll: ball.roll }
	: { curve: 0 };

export function setBall(gl, at, ball) {
	for (const [name, value] of Object.entries(settingsOf(ball))) {
		if (!at[name]) continue;
		if (name === 'roll') gl.uniformMatrix3fv(at.roll, false, value);
		else if (value.length) gl.uniform3fv(at[name], value);
		else gl.uniform1f(at[name], value);
	}
}

// Curves the world into a ball when it is seen from far away. The land lies around the top of the ball as if it had been
// wrapped onto it, and the ball rolls below the camera, so that the place in the middle of the picture is always on top.
// The same is done for corners in shaders.js.

/** How many times the radius of the land the ball has: the smaller, the rounder. */
const SIZE = 1.25;
/** It begins to curve at this share of the farthest distance, and is a ball at the other. */
const FLAT_UNTIL = .2, ROUND_FROM = .72;
/** Flatter than this nobody sees it. */
const LEAST = 2e-6;

export const isGlobeOn = new URLSearchParams(location.search).has('globe');

/** How round the world is, from 0 to 1. */
export function roundness(camera) {
	const at = Math.log(camera.d / camera.farthest / FLAT_UNTIL) / Math.log(ROUND_FROM / FLAT_UNTIL), share = Math.min(1, Math.max(0, at));
	return share * share * (3 - 2 * share);
}

export class Ball {
	/**
	 * @param middle the middle of the land, and where the camera looks: x and z
	 * @param base   the height of the sea. All heights count from the bottom of the world
	 * @param eye    where the camera is
	 */
	constructor(amount, { middle, radius }, base, focus, eye) {
		this.amount = amount;
		this.curve = amount / (radius * SIZE);
		this.radius = 1 / this.curve;
		/** Relative to the eye, on the flat map: the middle of the land, and the place that is on top. */
		this.pole = [middle[0] - eye[0], base - eye[1], middle[1] - eye[2]];
		this.top = [focus[0] - eye[0], base - eye[1], focus[1] - eye[2]];
		this.centre = [this.top[0], this.top[1] - this.radius, this.top[2]];
		const x = focus[0] - middle[0], z = focus[1] - middle[1], far = Math.hypot(x, z);
		const share = far ? Math.sin(far * this.curve) / far : 0, a = x * share, b = z * share;
		const c = Math.cos(far * this.curve), k = 1 / (1 + c);
		/** Turns the ball so that the place in the middle is on top. Column by column. */
		this.roll = [1 - a * a * k, a, -a * b * k, -a, c, -b, -a * b * k, b, 1 - b * b * k];
	}

	static of(camera, about, base, eye) {
		const amount = isGlobeOn && about.kind === 'land' ? roundness(camera) : 0;
		return amount / (about.radius * SIZE) > LEAST ? new Ball(amount, about, base, [camera.x, camera.z], eye) : null;
	}

	/** Where a place of the flat map is. Both are relative to the eye. */
	bend(x, y, z) {
		const { pole, roll, centre } = this, east = x - pole[0], south = z - pole[2], far = Math.hypot(east, south);
		const high = this.radius + y - pole[1], share = far ? Math.sin(far * this.curve) / far : 0;
		const at = [east * share * high, Math.cos(far * this.curve) * high, south * share * high];
		return [0, 1, 2].map(i => centre[i] + roll[i] * at[0] + roll[3 + i] * at[1] + roll[6 + i] * at[2]);
	}

	/** Which x and z a ray from the eye meets, relative to the eye on the flat map. Null when it passes by. */
	meet(ray, lift) {
		const { centre, roll } = this, long = Math.hypot(...ray), along = ray.map(v => v / long), size = this.radius + lift;
		const middle = along[0] * centre[0] + along[1] * centre[1] + along[2] * centre[2];
		const inside = size * size - (centre[0] ** 2 + centre[1] ** 2 + centre[2] ** 2 - middle * middle);
		if (inside < 0) return null;
		const to = middle - Math.sqrt(inside), hit = along.map((v, i) => (v * to - centre[i]) / size);
		// Rolled back
		const [x, y, z] = [0, 1, 2].map(i => roll[i * 3] * hit[0] + roll[i * 3 + 1] * hit[1] + roll[i * 3 + 2] * hit[2]);
		const flat = Math.hypot(x, z), far = Math.atan2(flat, y) * this.radius;
		return [this.pole[0] + (flat ? x / flat * far : 0), this.pole[2] + (flat ? z / flat * far : 0)];
	}
}

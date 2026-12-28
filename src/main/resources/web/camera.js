// Looks at a place on the ground from a distance, and works out what that means for the picture.
import { BOTTOM, GROUND, ROOFS } from './heights.js';
import { TALLEST, widthOf } from './levels.js';
import { touch } from './redraw.js';

/** Where the camera looks between islands, until it has been over one. */
const ISLANDS = 64;
export const NEAREST = 12;
/** Nobody comes farther away than this, and at least so far there is something to see. */
const FARTHEST = 30000, HORIZON = 9000;
/** All of a world fits into the window with this much room to spare. */
const SPARE = 1.15;
/** Half of what the lens takes in from top to bottom, in radians. */
const LENS = .42;
/** Below this many degrees the view turns more and more into a flat map. */
const FLAT_BELOW = 40;
/** The camera never tips lower than this on its own to look over a roof. */
const LEAST_PITCH = 20;

const radians = degrees => degrees * Math.PI / 180;

export class Camera {
	#city;
	/** Whether it looks as steeply as wanted, with no building in the way. Then it follows at once. */
	#isFree = true;

	/** x and z: the place in the middle. d: the distance in blocks. p: degrees from straight down. r: turn in degrees. */
	constructor(city) {
		this.#city = city;
		this.home();
	}

	/** Goes where the open world is looked at first. */
	home() {
		const { sea, kind } = this.#city.about;
		[this.x, this.z, this.d, this.p, this.r] = homeOf(this.#city.about);
		this.y = kind === 'floating' ? ISLANDS : sea + 3;
		/** The height of what it looks at when that is above the ground, or null. */
		this.lookUp = null;
		/** The pitch it really has: it looks more steeply where a building would be in the way. */
		this.shownPitch = undefined;
	}

	/** The distance from which all of the open world is in the picture. There is nothing to see from farther away. */
	get farthest() {
		const narrow = Math.min(1, innerWidth / innerHeight);
		return Math.min(FARTHEST, this.#city.about.radius * SPARE / Math.tan(LENS) / narrow);
	}

	/** The nearest place of the open world. */
	within(x, z) {
		const { middle, radius } = this.#city.about, [dx, dz] = [x - middle[0], z - middle[1]];
		const share = Math.min(1, radius / Math.hypot(dx, dz));
		return share < 1 ? [middle[0] + dx * share, middle[1] + dz * share] : [x, z];
	}

	/** Nobody gets lost in the sea around the world. */
	keepInside() {
		[this.x, this.z] = this.within(this.x, this.z);
		this.d = Math.min(this.farthest, Math.max(NEAREST, this.d));
	}

	/** Follows the ground, and stays above ground and roofs. */
	stand(dt) {
		const [backX, backZ] = this.#behind(this.shownPitch ?? this.p);
		this.#city.heights.keepAround([[this.x, this.z], [backX, backZ]]);
		const ground = Math.max(this.#floor(), this.lookUp ?? BOTTOM) + 2;
		const isFirst = this.shownPitch === undefined;
		if (Math.abs(ground - this.y) > .05) {
			this.y += (ground - this.y) * (isFirst ? 1 : 1 - Math.exp(-dt / 250));
			touch();
		}
		let pitch = this.p;
		while (pitch > LEAST_PITCH && this.#isBlocked(pitch)) pitch -= 2;
		if (isFirst || this.#isFree && pitch === this.p) {
			this.shownPitch = pitch;
		} else if (Math.abs(pitch - this.shownPitch) > .02) {
			// Quickly out of a building, slowly back
			this.shownPitch += (pitch - this.shownPitch) * (1 - Math.exp(-dt / (pitch < this.shownPitch ? 70 : 260)));
			touch();
		} else {
			this.shownPitch = pitch;
		}
		if (this.p < LEAST_PITCH) this.shownPitch = this.p;
		this.#isFree = this.shownPitch === this.p;
	}

	#floor() {
		const { kind, sea } = this.#city.about, height = this.#city.heights.at(this.x, this.z, GROUND);
		// Stays as high as it is until that is here
		if (height === null) return this.y - 2;
		// Between islands there is nothing to stand on: stays as high as it is
		if (kind === 'floating') return height > BOTTOM ? height : this.y - 2;
		return Math.max(sea - 1, height);
	}

	/** Over which block it stands when it looks down so steeply. */
	#behind(degrees) {
		const back = Math.sin(radians(degrees)) * this.d, turn = radians(this.r);
		return [this.x - back * Math.sin(turn), this.z + back * Math.cos(turn)];
	}

	#isBlocked(degrees) {
		const pitch = radians(degrees), [x, z] = this.#behind(degrees);
		const lowest = Math.max(this.#groundAround(x, z) + 5, this.#city.heights.atLeast(x, z, ROOFS) + 3);
		return this.y + Math.cos(pitch) * this.d < lowest;
	}

	#groundAround(x, z) {
		return Math.max(BOTTOM, ...[[0, 0], [-6, 0], [6, 0], [0, -6], [0, 6]].map(([dx, dz]) =>
			this.#city.heights.atLeast(x + dx, z + dz, GROUND)));
	}

	/** From how far away the colour of the sky covers more and more. */
	get fogFrom() {
		return Math.max(2600, this.reach * 1.7);
	}

	/** Works out the matrix, and what lies in the picture. Heights in here are counted from the bottom of the world. */
	aim(width, height) {
		const degrees = this.shownPitch ?? this.p, pitch = radians(degrees), turn = radians(this.r);
		// Seen from straight above, the camera goes far away and zooms in, so that towers do not lean
		const angled = Math.min(1, degrees / FLAT_BELOW), away = Math.max(this.d * 12, 900);
		this.reach = away + (this.d - away) * angled * angled * (3 - 2 * angled);
		this.zoom = this.reach / this.d / Math.tan(LENS);
		/** How many degrees it leans, and how many blocks lie in a pixel in the middle of the picture. */
		this.lean = degrees;
		this.blocksPerPixel = 2 * this.d * Math.tan(LENS) / height;
		const near = Math.max(.4, this.d * .02, (this.reach - this.d) * .9 - 320);
		const far = Math.max(HORIZON, this.d * 6) + this.reach;

		const back = [Math.sin(pitch) * -Math.sin(turn), Math.cos(pitch), Math.sin(pitch) * Math.cos(turn)];
		const right = [Math.cos(turn), 0, Math.sin(turn)];
		const up = [back[1] * right[2] - back[2] * right[1], back[2] * right[0] - back[0] * right[2],
			back[0] * right[1] - back[1] * right[0]];
		Object.assign(this, { near, far, back, right, up, forward: [Math.sin(turn), 0, -Math.cos(turn)] });

		const eye = [this.x + back[0] * this.reach, this.y - BOTTOM + back[1] * this.reach, this.z + back[2] * this.reach];
		eye[1] = Math.max(eye[1], this.#city.heights.atLeast(eye[0], eye[2], GROUND) - BOTTOM + 3);
		this.eye = eye;

		// Everything is drawn relative to the eye, so the matrix only turns and projects
		const lens = [this.zoom * height / width, 0, 0, 0, 0, this.zoom, 0, 0,
			0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0];
		const turned = [right[0], up[0], back[0], 0, right[1], up[1], back[1], 0, right[2], up[2], back[2], 0, 0, 0, 0, 1];
		this.matrix = multiply(lens, turned);
		this.edges = this.#edges(1);
		/** The same with some room around, for loading what may come into the picture next. */
		this.wideEdges = this.#edges(.6);
	}

	/** The four sides of the picture as planes: a point is inside when its product with all of them is above 0. */
	#edges(inset) {
		const row = i => [0, 1, 2, 3].map(j => this.matrix[j * 4 + i]);
		const w = row(3);
		return [row(0), row(0).map(v => -v), row(1), row(1).map(v => -v)].map(side => side.map((v, i) => w[i] + v * inset));
	}

	/** Whether any of a box may be in the picture. Its corner is relative to the eye. */
	sees(x, y, z, size, height, edges = this.edges) {
		return edges.every(e => e[0] * (e[0] > 0 ? x + size : x) + e[1] * (e[1] > 0 ? y + height : y)
			+ e[2] * (e[2] > 0 ? z + size : z) + e[3] > 0);
	}

	/** Whether a piece is in the picture, or just outside of it. */
	isBeside({ level, x, z }) {
		const width = widthOf(level), { eye } = this;
		return this.sees(x * width - eye[0], -eye[1], z * width - eye[2], width, TALLEST, this.wideEdges);
	}

	/** The place on the ground under a point of the picture. Null in the sky. */
	groundAt(px, py, width, height) {
		const a = (px / width * 2 - 1) * width / height / this.zoom, b = (1 - py / height * 2) / this.zoom;
		const ray = [0, 1, 2].map(i => this.right[i] * a + this.up[i] * b - this.back[i]);
		if (ray[1] > -.05) return null;
		const far = (this.y - BOTTOM - this.eye[1]) / ray[1];
		return [this.eye[0] + ray[0] * far, this.eye[2] + ray[2] * far];
	}
}

function multiply(a, b) {
	const out = new Float64Array(16);
	for (let i = 0; i < 4; i++) {
		for (let j = 0; j < 4; j++) {
			for (let k = 0; k < 4; k++) out[j * 4 + i] += a[k * 4 + i] * b[j * 4 + k];
		}
	}
	return out;
}

// Keeps the camera on a player, until somebody moves the map or the player is gone.
import { FARTHEST } from './camera.js';
import { touch } from './redraw.js';
import { roster } from './roster.js';

/** Farther away than FAR a player is a dot in the city, so the camera comes as close as NEAR. */
const FAR = 400, NEAR = 250;
/** The camera is this many milliseconds behind, which rounds off the corners players make. */
const BEHIND = 250;
/** What lies further away than this many times the camera's distance is skipped instead of flown over and loaded. */
const SKIP = 6;
/** Closer than this part of the distance is less than a pixel. */
const THERE = .0003;
const isCalm = matchMedia('(prefers-reduced-motion: reduce)');

let distance = null, lastDistance;

export const follow = {
	/** The id of the player, or null. */
	id: null,
	/** Called when somebody else, or nobody, is followed. */
	listeners: [],

	start(id) {
		distance = undefined;
		change(id);
	},

	stop() {
		if (this.id !== null) change(null);
	},

	toggle(id) {
		if (id === this.id) this.stop();
		else this.start(id);
	},

	/** Moves the camera on, once for each frame. */
	move(camera, dt, now) {
		const player = this.id !== null && roster.find(this.id);
		if (!player) {
			camera.lookUp = null;
			return this.stop();
		}
		const share = isCalm.matches ? 1 : 1 - Math.exp(-dt / BEHIND), [x, y, z] = player.at(now);
		camera.lookUp = y;
		comeNear(camera, share);
		const far = Math.hypot(x - camera.x, z - camera.z), most = camera.d * SKIP;
		if (far === 0) return;
		if (far < camera.d * THERE) {
			Object.assign(camera, { x, z });
		} else {
			const skipped = Math.max(0, 1 - most / far), part = skipped + (1 - skipped) * share;
			camera.x += (x - camera.x) * part;
			camera.z += (z - camera.z) * part;
		}
		touch();
	},
};

function change(id) {
	follow.id = id;
	follow.listeners.forEach(tell => tell());
}

/** Only at the start, and only until somebody zooms. */
function comeNear(camera, share) {
	if (distance === undefined) distance = camera.d > FAR ? NEAR : null;
	else if (camera.d !== lastDistance) distance = null;
	if (distance === null) return;
	const isThere = Math.abs(camera.d / distance - 1) < .002;
	camera.d = isThere ? distance : Math.min(FARTHEST, camera.d * (distance / camera.d) ** share);
	lastDistance = camera.d;
	if (isThere) distance = null;
	touch();
}

// Who is gone is let go at once, not with the next frame: a hidden page has none
roster.listeners.push(() => {
	if (follow.id !== null && !roster.find(follow.id)) follow.stop();
});

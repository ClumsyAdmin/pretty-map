// Glides the camera to a place, until it is there or somebody moves the map.
import { touch } from './redraw.js';

/** The camera gets there about this fast, in milliseconds. */
const PACE = 160;
/** What lies further away than this many times the camera's distance is skipped instead of flown over and loaded. */
const SKIP = 6;
/** Closer than this part of the distance is less than a pixel. */
const THERE = .0003;
const isCalm = matchMedia('(prefers-reduced-motion: reduce)');

let goal = null, lastDistance;

/** How much of the way to go in this frame. */
export const shareOf = (dt, pace) => isCalm.matches ? 1 : 1 - Math.exp(-dt / pace);

/** Moves the camera a share of the way to a place. Returns whether it is there. */
export function moveTowards(camera, wantedX, z, share) {
	const x = camera.nearest(wantedX);
	const far = Math.hypot(x - camera.x, z - camera.z), most = camera.d * SKIP;
	if (far < camera.d * THERE) {
		Object.assign(camera, { x, z });
		return true;
	}
	const skipped = Math.max(0, 1 - most / far), part = skipped + (1 - skipped) * share;
	camera.x += (x - camera.x) * part;
	camera.z += (z - camera.z) * part;
	return false;
}

/** Zooms a share of the way to a distance. Returns whether it is there. */
export function zoomTowards(camera, wanted, share) {
	const distance = Math.min(wanted, camera.farthest);
	const isThere = Math.abs(camera.d / distance - 1) < .002;
	camera.d = isThere ? distance : camera.d * (distance / camera.d) ** share;
	return isThere;
}

export const travel = {
	/** Called when the camera is there. */
	onRest: () => {},

	/** @param distance how far the camera ends up from the place. Without one it stays as far as it is */
	to(x, z, distance = null) {
		goal = { x, z, distance };
		lastDistance = undefined;
		touch();
	},

	stop() {
		goal = null;
	},

	/** Moves the camera on, once for each frame. */
	move(camera, dt) {
		if (!goal) return;
		const share = shareOf(dt, PACE);
		// Somebody zooms, and knows better
		if (lastDistance !== undefined && camera.d !== lastDistance) goal.distance = null;
		if (goal.distance !== null && zoomTowards(camera, goal.distance, share)) goal.distance = null;
		lastDistance = camera.d;
		if (moveTowards(camera, ...camera.within(goal.x, goal.z), share) && goal.distance === null) {
			goal = null;
			this.onRest();
		}
		touch();
	},
};

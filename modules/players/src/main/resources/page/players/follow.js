// Keeps the camera on a player, until somebody moves the map or the player is gone.
import { lead } from '../lead.js';
import { touch } from '../redraw.js';
import { moveTowards, shareOf, travel, zoomTowards } from '../travel.js';
import { roster } from './roster.js';

/** Farther away than FAR a player is a dot in the city, so the camera comes as close as NEAR. */
const FAR = 400, NEAR = 250;
/** The camera is this many milliseconds behind, which rounds off the corners players make. */
const BEHIND = 250;

let distance = null, lastDistance;

export const follow = {
	/** The id of the player, or null. */
	id: null,
	/** Called when somebody else, or nobody, is followed. */
	listeners: [],

	start(id) {
		distance = undefined;
		travel.stop();
		change(id);
		lead.take(leader);
	},

	stop() {
		if (this.id !== null) lead.stop();
	},

	toggle(id) {
		if (id === this.id) this.stop();
		else this.start(id);
	},
};

const leader = {
	move(camera, dt, now) {
		const player = roster.find(follow.id);
		if (!player) return follow.stop();
		const share = shareOf(dt, BEHIND), [x, y, z] = player.at(now);
		camera.lookUp = y;
		comeNear(camera, share);
		if (x === camera.x && z === camera.z) return;
		moveTowards(camera, x, z, share);
		touch();
	},

	end: () => change(null),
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
	if (zoomTowards(camera, distance, share)) distance = null;
	lastDistance = camera.d;
	touch();
}

// Who is gone is let go at once, not with the next frame: a hidden page has none
roster.listeners.push(() => {
	if (follow.id !== null && !roster.find(follow.id)) follow.stop();
});

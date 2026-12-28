// Who is on the map, and where. The server speaks once a second; in between, players glide to where they went.
import { parts } from '../parts.js';
import { wake } from '../redraw.js';

const TENTHS = 10;
/** A little more than the second between two messages, so nobody stops and starts. */
const GLIDE = 1100;
/** Further than this in a second is a teleport, not a walk. */
const TELEPORT = 80;

class Player {
	/** `face` is the key of a picture, empty when there is none, and undefined when the map shows no faces. */
	constructor([id, name, x, y, z, turn, doing, face]) {
		Object.assign(this, { id, name, face });
		this.#stand([x, y, z, turn, doing]);
	}

	#stand(place) {
		this.from = this.to = blocks(place);
		[, , , this.turn, this.doing] = place;
		this.since = -Infinity;
	}

	goTo(place, now) {
		const from = this.at(now), to = blocks(place);
		if (Math.hypot(...to.map((v, i) => v - from[i])) > TELEPORT) return this.#stand(place);
		Object.assign(this, { from, to, turn: place[3], doing: place[4], since: now });
	}

	at(now) {
		if (!this.isGliding(now)) return this.to;
		// The time of a frame may lie a little before the message that came just ahead of it
		const share = Math.max(0, now - this.since) / GLIDE;
		return this.to.map((v, i) => this.from[i] + (v - this.from[i]) * share);
	}

	isGliding(now) {
		return now - this.since < GLIDE;
	}
}

const blocks = ([x, y, z]) => [x / TENTHS, y / TENTHS, z / TENTHS];

export const roster = {
	/** In the order of the server, whose messages count on it. */
	players: [],
	/** Called after every message, with whether others than before are here, or look different. */
	listeners: [],

	find(id) {
		return this.players.find(player => player.id === id);
	},

	/** Takes everybody as [id, name, x, y, z, turn, doing, face]. `doing` is one of DOING in poses.js. */
	replace(list) {
		const now = performance.now(), known = new Map(this.players.map(player => [player.id, player]));
		this.players = list.map(entry => {
			const player = known.get(entry[0]);
			if (player?.name !== entry[1]) return new Player(entry);
			player.goTo(entry.slice(2, 7), now);
			player.face = entry[7];
			return player;
		});
		this.listeners.forEach(tell => tell(true));
	},

	/** Takes those who moved, one after the other: place in the list, x, y, z, turn, doing. */
	move(numbers) {
		const now = performance.now();
		for (let i = 0; i < numbers.length; i += 6) this.players[numbers[i]]?.goTo(numbers.slice(i + 1, i + 6), now);
		this.listeners.forEach(tell => tell(false));
	},
};

parts.on('players', {
	hear({ all, moved }) {
		if (all) roster.replace(all);
		else roster.move(moved);
		wake();
	},
	forget: () => roster.replace([]),
});

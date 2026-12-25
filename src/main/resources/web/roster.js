// Who is on the map, and where. The server speaks once a second; in between, players glide to where they went.
const TENTHS = 10;
/** A little more than the second between two messages, so nobody stops and starts. */
const GLIDE = 1100;
/** Further than this in a second is a teleport, not a walk. */
const TELEPORT = 80;

class Player {
	constructor([id, name, ...place]) {
		Object.assign(this, { id, name });
		this.#stand(place);
	}

	#stand(place) {
		this.from = this.to = blocks(place);
		this.turn = place[3];
		this.since = -Infinity;
	}

	goTo(place, now) {
		const from = this.at(now), to = blocks(place);
		if (Math.hypot(...to.map((v, i) => v - from[i])) > TELEPORT) return this.#stand(place);
		Object.assign(this, { from, to, turn: place[3], since: now });
	}

	at(now) {
		const share = Math.min(1, (now - this.since) / GLIDE);
		return this.to.map((v, i) => this.from[i] + (v - this.from[i]) * share);
	}

	isGliding(now) {
		return now - this.since < GLIDE;
	}
}

const blocks = ([x, y, z]) => [x / TENTHS, y / TENTHS, z / TENTHS];

export const roster = {
	players: [],
	/** Called after every message. */
	onChange: () => {},

	/** Takes everybody as [id, name, x, y, z, turn]. */
	replace(list) {
		const now = performance.now(), known = new Map(this.players.map(player => [player.id, player]));
		this.players = list.map(entry => {
			const player = known.get(entry[0]);
			if (player?.name !== entry[1]) return new Player(entry);
			player.goTo(entry.slice(2), now);
			return player;
		});
		this.onChange();
	},

	/** Takes those who moved, one after the other: place in the list, x, y, z, turn. */
	move(numbers) {
		const now = performance.now();
		for (let i = 0; i < numbers.length; i += 5) this.players[numbers[i]]?.goTo(numbers.slice(i + 1, i + 5), now);
		this.onChange();
	},
};

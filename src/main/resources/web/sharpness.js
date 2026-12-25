// Finds out how much detail this computer can draw smoothly, and remembers it for the next visit.
const KEY = 'sharp';
const START = 4, LEAST = 1.5, MOST = 10, MOST_ON_PHONES = 2;
const LOOK_EVERY = 500;
/** Loading takes this long; until then a low frame rate says nothing. */
const SETTLED = 4000;
const SMOOTH = 56, POOR = 45;

export class Sharpness {
	#most;
	#cap;
	#frames = 0;
	#since = performance.now();
	#slow = 0;
	#quick = 0;
	/** How far real blocks reach, in pieces. */
	value;
	framesPerSecond = 0;

	constructor() {
		const wanted = new URLSearchParams(location.search).get('sharp');
		this.#most = matchMedia('(pointer: coarse)').matches ? MOST_ON_PHONES : +(wanted ?? MOST);
		const kept = +localStorage.getItem(KEY);
		this.value = Math.min(this.#most, kept || START);
		this.#cap = kept ? Math.min(this.#most, this.value * 1.25) : this.#most;
	}

	/** For measuring. */
	fix(value) {
		this.value = this.#cap = value;
	}

	/** Nothing was drawn, so there is nothing to count. */
	rest(now) {
		this.#frames = 0;
		this.#since = now;
	}

	count(now, isLoading) {
		this.#frames++;
		if (now - this.#since <= LOOK_EVERY) return;
		this.framesPerSecond = Math.round(this.#frames * 1000 / (now - this.#since));
		if (this.#frames > 5 && now > SETTLED) this.#adapt(isLoading);
		this.rest(now);
	}

	#adapt(isLoading) {
		const fps = this.framesPerSecond;
		this.#slow = fps < POOR || fps < SMOOTH && this.value > 3 ? this.#slow + 1 : 0;
		this.#quick = fps > SMOOTH && !isLoading ? this.#quick + 1 : 0;
		if (this.#slow > 1) {
			this.value = this.#cap = Math.max(fps < POOR ? LEAST : 3, this.value * .85);
			this.#slow = 0;
			localStorage.setItem(KEY, this.value);
		} else if (this.#quick > 5 && this.value < this.#cap) {
			this.value = Math.min(this.#cap, this.value * 1.25);
			this.#quick = 0;
			if (this.value === this.#most) localStorage.setItem(KEY, this.value);
		}
	}
}

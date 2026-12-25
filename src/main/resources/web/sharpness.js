// Finds out how much detail this computer can draw smoothly, and remembers it for the next visit.
const KEY = 'sharp';
/**
 * How far real blocks reach, in pieces, and how many pixels the picture has per point of the page. The best come first.
 * Fewer pixels help when the graphics chip is slow at filling them, fewer blocks when it is slow at everything else.
 */
const STEPS = [[10, 2], [8, 2], [6.25, 2], [5, 2], [4, 2], [3.4, 2], [3, 1.5], [2.5, 1.5], [2, 1.25], [2, 1], [1.5, 1],
	[1.5, .75], [1.5, .5]];
const START = 4, MOST_ON_PHONES = 2;
const LOOK_EVERY = 500;
/** Until the first picture is complete, but no longer than this, a low frame rate says nothing. */
const SETTLED = 10_000;
/** Shares of the frames that the screen can show. */
const SMOOTH = .93, POOR = .75, TERRIBLE = .4;
/** Nobody needs more frames per second than this, even if the screen can show them. */
const ENOUGH = 60;

export class Sharpness {
	#steps;
	#at;
	#best = 0;
	#frames = 0;
	#since = 0;
	#slow = 0;
	#quick = 0;
	#isSettled = false;
	/** The frames per second of the page while it rests: some screens and batteries allow only 30. */
	#possible = ENOUGH;
	#restFrames = 0;
	#restSince = 0;
	#fixed = null;
	framesPerSecond = 0;

	constructor() {
		const most = matchMedia('(pointer: coarse)').matches ? MOST_ON_PHONES : STEPS[0][0];
		const wanted = +(new URLSearchParams(location.search).get('sharp') ?? most);
		const kept = JSON.parse(localStorage.getItem(KEY) ?? 'null');
		this.#steps = stepsFor(Math.min(wanted, most));
		const start = Array.isArray(kept) ? kept : [START, 2];
		this.#at = Math.max(0, this.#steps.findIndex(([reach, density]) => reach <= start[0] && density <= start[1]));
		// What was too much last time is tried again once, one step at a time
		if (Array.isArray(kept)) this.#best = Math.max(0, this.#at - 1);
	}

	/** How far real blocks reach, in pieces. */
	get value() {
		return this.#fixed ?? this.#steps[this.#at][0];
	}

	/** The most pixels per point of the page. */
	get density() {
		return this.#fixed ? STEPS[0][1] : this.#steps[this.#at][1];
	}

	/** For measuring. */
	fix(value) {
		this.#fixed = value;
	}

	/** Nothing was drawn. Shows how many frames there could be. */
	rest(now) {
		this.#frames = 0;
		this.#since = now;
		if (!this.#restSince) this.#restSince = now;
		this.#restFrames++;
		if (now - this.#restSince < LOOK_EVERY) return;
		this.#possible = Math.min(ENOUGH, (this.#restFrames - 1) * 1000 / (now - this.#restSince));
		this.#restSince = this.#restFrames = 0;
	}

	count(now, isLoading) {
		this.#restSince = this.#restFrames = 0;
		this.#isSettled ||= !isLoading || now > SETTLED;
		this.#frames++;
		if (now - this.#since <= LOOK_EVERY) return;
		this.framesPerSecond = Math.round(this.#frames * 1000 / (now - this.#since));
		if (this.#frames > 3 && this.#isSettled && this.#fixed === null) this.#adapt(isLoading);
		this.#frames = 0;
		this.#since = now;
	}

	#adapt(isLoading) {
		const share = this.framesPerSecond / this.#possible;
		// While there is plenty of detail, every missing frame counts
		this.#slow = share < (this.value > 3 ? SMOOTH : POOR) ? this.#slow + 1 : 0;
		this.#quick = share > SMOOTH && !isLoading ? this.#quick + 1 : 0;
		if (this.#slow > 1) {
			this.#at = this.#best = Math.min(this.#steps.length - 1, this.#at + (share < TERRIBLE ? 2 : 1));
			this.#slow = 0;
			this.#remember();
		} else if (this.#quick > 5 && this.#at > this.#best) {
			this.#at--;
			this.#quick = 0;
			if (this.#at === this.#best) this.#remember();
		}
	}

	#remember() {
		localStorage.setItem(KEY, JSON.stringify(this.#steps[this.#at]));
	}
}

/** Leaves out steps that make no difference on this screen. */
function stepsFor(most) {
	const seen = new Set();
	return STEPS.map(([reach, density]) => [Math.min(reach, most), Math.min(density, devicePixelRatio)]).filter(step => {
		const isNew = !seen.has(String(step));
		seen.add(String(step));
		return isNew;
	});
}

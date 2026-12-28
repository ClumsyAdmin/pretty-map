// Draws the line that is measured over the map. It lies over everything, so that houses never hide a part of it, and goes along
// with each picture without the city being drawn for it.
import { BOTTOM } from './heights.js';

/** Nearer to the eye than this, in blocks, nothing is drawn. */
const NEAREST = 1;
const SPACE = 'http://www.w3.org/2000/svg';

function add(to, name, kind) {
	const element = to.appendChild(document.createElementNS(SPACE, name));
	element.setAttribute('class', kind);
	return element;
}

export class MeasurePicture {
	#canvas;
	#svg = document.createElementNS(SPACE, 'svg');
	#area;
	#edge;
	#line;
	#dots;
	#middle;
	/** x, height and z of each place along the line, and of each point that was set. */
	#places = [];
	#points = [];
	#isClosed = false;

	constructor(canvas) {
		this.#canvas = canvas;
		this.#svg.id = 'measured';
		this.#svg.ariaHidden = 'true';
		this.#svg.toggleAttribute('hidden', true);
		[this.#area, this.#edge, this.#line, this.#dots, this.#middle] = ['area', 'edge', 'line', 'dots', 'middle']
			.map(kind => add(this.#svg, 'path', kind));
		canvas.after(this.#svg);
	}

	show(isShown) {
		this.#svg.toggleAttribute('hidden', !isShown);
	}

	take(places, points, isClosed) {
		this.#places = places;
		this.#points = points;
		this.#isClosed = isClosed;
	}

	/** Marks the middle of the map, where a key sets the next point. */
	showMiddle(isShown) {
		this.#middle.setAttribute('d', isShown ? 'M-8 0H8M0 -8V8' : '');
	}

	draw() {
		const seen = this.#places.map(place => this.#look(place)), line = this.#path(seen, false);
		this.#edge.setAttribute('d', line);
		this.#line.setAttribute('d', line);
		this.#area.setAttribute('d', this.#isClosed ? this.#path(seen, true) : '');
		// A line without length and with round ends is a dot
		this.#dots.setAttribute('d', this.#points.map(point => this.#look(point)).filter(([, , depth]) => depth > NEAREST)
			.map(look => `M${this.#onScreen(look)}h0`).join(''));
	}

	isAtFirst(x, y, near) {
		const look = this.#look(this.#points[0]);
		if (look[2] < NEAREST) return false;
		const [left, top] = this.#onScreen(look);
		return Math.hypot(left - x, top - y) <= near;
	}

	/** Where a place is for the eye: to the right, up, and how far away. */
	#look([x, y, z]) {
		const { matrix: m } = view, eye = view.eye(), at = [x - eye[0], y - BOTTOM - eye[1], z - eye[2]];
		return [0, 1, 3].map(axis => m[axis] * at[0] + m[axis + 4] * at[1] + m[axis + 8] * at[2] + m[axis + 12]);
	}

	#onScreen([across, up, depth]) {
		return [(across / depth + 1) / 2 * this.#canvas.clientWidth, (1 - up / depth) / 2 * this.#canvas.clientHeight]
			.map(at => Math.round(at * 10) / 10);
	}

	/** The line as far as it lies before the eye. Around an area it stays in one piece. */
	#path(looks, isArea) {
		let path = '', isGoingOn = false;
		looks.forEach((look, i) => {
			const last = looks[i - 1], isSeen = look[2] >= NEAREST;
			if (last && isSeen !== last[2] >= NEAREST) {
				const share = (NEAREST - last[2]) / (look[2] - last[2]);
				path += `${isGoingOn ? 'L' : 'M'}${this.#onScreen(last.map((from, axis) => axis === 2 ? NEAREST : from + (look[axis] - from) * share))}`;
				isGoingOn = isSeen || isArea;
			}
			if (!isSeen) return;
			path += `${isGoingOn ? 'L' : 'M'}${this.#onScreen(look)}`;
			isGoingOn = true;
		});
		return path;
	}
}

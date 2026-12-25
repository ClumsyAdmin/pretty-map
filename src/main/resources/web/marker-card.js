// Shows what a marker says, next to the place where it was clicked.
import { readText } from './marker-text.js';

const EDGE = 12, AWAY = 14, ZERO = 64;
const card = document.querySelector('#card');

export class Card {
	#marker = null;
	/** Where it stays: a place in the world. */
	place;
	/** The id of the layer the marker is in. */
	layer;

	constructor(onClose) {
		card.querySelector('button').onclick = onClose;
	}

	get marker() {
		return this.#marker;
	}

	show(marker, place) {
		this.#marker = marker;
		this.place = place;
		const [name, detail] = card.querySelectorAll('strong, p');
		name.textContent = marker.label ?? '';
		detail.replaceChildren(readText(marker.detail ?? ''));
		detail.hidden = !marker.detail;
		card.hidden = false;
	}

	hide() {
		this.#marker = null;
		card.hidden = true;
	}

	focus() {
		card.focus({ preventScroll: true });
	}

	/** Follows its place while the map moves, and stays inside the window. */
	follow({ matrix: m, eye }) {
		if (!this.#marker) return;
		const [x, y, z] = [this.place[0] - eye[0], this.place[1] + ZERO - eye[1], this.place[2] - eye[2]];
		const [across, up, depth] = [0, 1, 3].map(axis => m[axis] * x + m[axis + 4] * y + m[axis + 8] * z + m[axis + 12]);
		card.style.visibility = depth > 0 ? '' : 'hidden';
		if (depth <= 0) return;
		const left = (across / depth + 1) / 2 * innerWidth, top = (1 - up / depth) / 2 * innerHeight;
		const { offsetWidth: width, offsetHeight: height } = card;
		const within = (value, size, whole) => Math.max(EDGE, Math.min(whole - size - EDGE, value));
		const isRoomBelow = top + AWAY + height + EDGE < innerHeight;
		card.style.transform = `translate(${Math.round(within(left - width / 2, width, innerWidth))}px, ${
			Math.round(within(isRoomBelow ? top + AWAY : top - AWAY - height, height, innerHeight))}px)`;
	}
}

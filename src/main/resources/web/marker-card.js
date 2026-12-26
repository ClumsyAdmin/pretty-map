// Shows what a marker says, in the panel.
import { follow } from './follow.js';
import { panel } from './panel.js';
import { readText } from './marker-text.js';
import { travel } from './travel.js';

const ZERO = 64;
/** A place that the panel would cover comes this far out from under it, in pixels. */
const CLEAR = 40;
/** How long it says that the coordinates are copied, in milliseconds. */
const SAID = 1500;
/** Space between a point and the frame around it. */
const AROUND = 5;
const card = document.querySelector('#card'), box = document.querySelector('#panel');
const frame = document.querySelector('#chosen'), coordinates = card.querySelector('#place');

export class Card {
	#marker = null;
	/** Where the marker was clicked: a place in the world. */
	place;
	/** The id of the layer the marker is in. */
	layer;
	#frameSize = '';

	/** Null while something else, or nothing, is open. */
	get marker() {
		return card.hidden ? null : this.#marker;
	}

	/** @param spot the x and z to be shown and copied. Null for a line, which is in many places */
	show(marker, place, spot) {
		this.#marker = marker;
		this.place = place;
		const [name, detail] = card.querySelectorAll('strong, p');
		name.textContent = marker.label ?? '';
		name.hidden = !marker.label;
		detail.replaceChildren(readText(marker.detail ?? ''));
		detail.hidden = !marker.detail;
		showCoordinates(spot);
		panel.open(card);
	}

	hide() {
		if (this.marker) panel.close();
	}

	focus() {
		card.focus({ preventScroll: true });
	}

	/** Makes the map move if the panel lies over the place. */
	uncover({ matrix: m, eye, x: nowX, z: nowZ }) {
		// Whoever follows a player keeps them in the middle
		if (follow.id !== null) return;
		const [x, y, z] = [this.place[0] - eye[0], this.place[1] + ZERO - eye[1], this.place[2] - eye[2]];
		const [across, up, depth] = [0, 1, 3].map(axis => m[axis] * x + m[axis + 4] * y + m[axis + 8] * z + m[axis + 12]);
		if (depth <= 0) return;
		const left = (across / depth + 1) / 2 * innerWidth, top = (1 - up / depth) / 2 * innerHeight;
		const over = box.getBoundingClientRect();
		if (left < over.left - CLEAR || left > over.right + CLEAR || top < over.top - CLEAR || top > over.bottom + CLEAR) return;
		// Up from under a panel at the bottom, and to the right from one at the side
		const isBelow = over.top > innerHeight / 3;
		const to = isBelow ? [left, over.top - CLEAR] : [over.right + CLEAR, top];
		const from = view.ground(left, top), there = view.ground(...to);
		if (from && there) travel.to(nowX + from[0] - there[0], nowZ + from[1] - there[1]);
	}

	/** Puts a frame around the point that is open. Lines and areas have a thicker line instead. */
	mark() {
		const sign = this.marker?.sign;
		const boxes = sign ? [sign.picture && sign.box, sign.label && sign.labelBox].filter(Boolean) : [];
		frame.hidden = !boxes.length;
		if (!boxes.length) return;
		const least = i => Math.min(...boxes.map(edges => edges[i])), most = i => Math.max(...boxes.map(edges => edges[i]));
		const left = least(0) - AROUND, top = least(1) - AROUND, size = `${most(2) - left + AROUND}px ${most(3) - top + AROUND}px`;
		if (size !== this.#frameSize) {
			[frame.style.width, frame.style.height] = size.split(' ');
			this.#frameSize = size;
		}
		frame.style.transform = `translate(${Math.round(left)}px, ${Math.round(top)}px)`;
	}
}

function showCoordinates(spot) {
	const [text, action] = coordinates.children;
	coordinates.hidden = !spot;
	if (!spot) return;
	const [x, z] = spot.map(Math.floor);
	text.textContent = `${x}, ${z}`;
	action.textContent = navigator.clipboard ? 'Copy' : '';
	// Browsers let only pages with https copy
	coordinates.disabled = !navigator.clipboard;
	coordinates.onclick = async () => {
		const isCopied = await navigator.clipboard.writeText(`${x} ${z}`).then(() => true, () => false);
		action.textContent = isCopied ? 'Copied' : 'Not copied';
		setTimeout(() => { action.textContent = 'Copy'; }, SAID);
	};
}

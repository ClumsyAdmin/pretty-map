// Shows what a marker says, in the panel.
import { card } from './card.js';
import { lead } from './lead.js';
import { readText } from './marker-text.js';
import { travel } from './travel.js';

const ZERO = 64;
/** A place that the panel would cover comes this far out from under it, in pixels. */
const CLEAR = 40;
/** Space between a point and the frame around it. */
const AROUND = 5;
const box = document.querySelector('#panel'), frame = document.querySelector('#chosen');

export class Card {
	/** Called when it closes. */
	closed;
	#marker = null;
	/** Where the marker was clicked: a place in the world. */
	place;
	/** The id of the layer the marker is in. */
	layer;
	#frameSize = '';

	constructor(closed) {
		this.closed = closed;
	}

	/** Null while something else, or nothing, is open. */
	get marker() {
		return card.isOf(this) ? this.#marker : null;
	}

	/**
	 * @param name what to call it when it has no label
	 * @param spot the x and z to be shown and copied. Null for a line, which is in many places
	 */
	show(marker, place, name, spot) {
		this.#marker = marker;
		this.place = place;
		card.show(this, marker.label ?? name, marker.detail && readText(marker.detail), spot);
	}

	hide() {
		card.hide(this);
	}

	focus() {
		card.focus();
	}

	/** Makes the map move if the panel lies over the place. */
	uncover({ matrix: m, eye, x: nowX, z: nowZ }) {
		// Whoever follows somebody keeps them in the middle
		if (lead.isTaken) return;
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

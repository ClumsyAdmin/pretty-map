// Names over the players' heads. They move on their own, without the city being drawn anew.
import { roster } from './roster.js';
import './view.js';

/** Heights in the picture are counted from the bottom of the world, and a name floats above the head. */
const ABOVE = 64 + 2.3;
const box = document.querySelector('#names');
const signs = new Map();
let camera, waiting = 0;

if (view.about.title) document.title = view.about.title;

window.onframe = (matrix, eye) => {
	camera = { matrix, eye };
	place(performance.now());
};

roster.onChange = () => {
	const ids = new Set(roster.players.map(player => player.id));
	for (const [id, sign] of signs) {
		if (ids.has(id)) continue;
		sign.remove();
		signs.delete(id);
	}
	glide();
};
view.touch();

function glide() {
	cancelAnimationFrame(waiting);
	const now = performance.now();
	place(now);
	if (roster.players.some(player => player.isGliding(now))) waiting = requestAnimationFrame(glide);
}

function place(now) {
	if (!camera) return;
	const { matrix, eye } = camera;
	for (const player of roster.players) {
		const sign = signFor(player), [x, y, z] = player.at(now);
		const spot = [x - eye[0], y + ABOVE - eye[1], z - eye[2], 1];
		const along = axis => spot.reduce((sum, value, i) => sum + matrix[i * 4 + axis] * value, 0);
		const depth = along(3);
		sign.hidden = depth <= 0;
		if (sign.hidden) continue;
		const left = (along(0) / depth + 1) / 2 * innerWidth, top = (1 - along(1) / depth) / 2 * innerHeight;
		sign.style.transform = `translate(${left}px, ${top}px) translate(-50%, -100%)`;
	}
}

function signFor({ id, name }) {
	let sign = signs.get(id);
	if (!sign) {
		sign = document.createElement('b');
		sign.textContent = name;
		signs.set(id, sign);
		box.append(sign);
	}
	return sign;
}

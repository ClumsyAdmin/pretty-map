// Names over the players' heads. They move on their own, without the city being drawn anew.
//
// No two names lie on top of each other. Where there is no room for a name only the face is shown, and where there is no
// room for that either, nothing: the list has everybody, and coming closer makes room. Who is followed comes first, then
// who is nearest. Switched off in the list of layers, only who is followed has a name.
import { isShown, listLayers } from '../layers.js';
import { parts } from '../parts.js';
import '../view.js';
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { choose } from './player-card.js';
import { roster } from './roster.js';

/** Heights in the picture are counted from the bottom of the world, and a name floats above the head. */
const ABOVE = 64 + 2.3;
/** The width and height of a sign with only a face, as in players.css. */
const SMALL = 20;
/** A sign that grows needs this much more room than one that stays as it is, so that nothing flips back and forth. */
const ROOM = 6;
/** Who comes first is decided this often, in milliseconds. */
const RANK_EVERY = 1000;
/** Who has a name already keeps it until somebody else is clearly nearer. */
const STAY = .8;
/** Steps in a pixel. Smaller movements nobody can see. */
const STEPS = 32;
/** How far beside a sign a click or a finger still counts, in pixels. */
const NEAR_MOUSE = 1, NEAR_FINGER = 12;
/** A click that moved further than this was meant for the map. */
const STILL = 6;
/** The first in the list of layers. No layer of markers can have this id. */
const LAYER = { id: ':players', name: 'Players', order: -Infinity, shown: true };
const GONE = 0, FACE = 1, NAME = 2;

const box = document.createElement('div');
box.id = 'names';
box.ariaHidden = 'true';
view.canvas.after(box);
let signs = [], camera, rankedAt = -Infinity, waiting = 0, isPlaced = false;

class Sign {
	left = 0;
	top = 0;
	/** Undefined until it has a place. */
	shows;

	constructor(player) {
		this.player = player;
		this.element = document.createElement('b');
		this.element.append(player.name);
		box.append(this.element);
	}

	/** Reading a size makes the browser lay out the page, so all signs are made first and measured then. */
	measure() {
		this.width ??= this.element.offsetWidth;
		this.height ??= this.element.offsetHeight;
	}

	/** The widest this sign may be here: its name, only its face, or nothing. Takes the room for itself. */
	fit(x, y, taken) {
		for (const kind of [NAME, FACE]) {
			const width = kind === NAME ? this.width : SMALL, height = kind === NAME ? this.height : SMALL;
			const left = x - width / 2, top = y - height, more = kind > this.shows ? ROOM : 0;
			if (left > innerWidth || top > innerHeight || left + width < 0 || y < 0) return GONE;
			if (isFree(taken, left - more, top - more, left + width + more, y + more)) {
				taken.push(left, top, left + width, y);
				this.box = [left, top, left + width, y];
				return kind;
			}
		}
		return GONE;
	}

	show(kind, x, y) {
		if (kind !== this.shows) {
			this.element.hidden = kind === GONE;
			this.element.classList.toggle('small', kind === FACE);
			this.shows = kind;
		}
		if (kind === GONE) return;
		const left = Math.round(x * STEPS) / STEPS, top = Math.round(y * STEPS) / STEPS;
		if (left === this.left && top === this.top) return;
		this.left = left;
		this.top = top;
		this.element.style.transform = `translate(${left}px, ${top}px) translate(-50%, -100%)`;
	}
}

/** `taken` holds left, top, right and bottom of each sign, one after the other. */
function isFree(taken, left, top, right, bottom) {
	for (let i = 0; i < taken.length; i += 4) {
		if (left < taken[i + 2] && right > taken[i] && top < taken[i + 3] && bottom > taken[i + 1]) return false;
	}
	return true;
}

function place(now) {
	if (!camera) return;
	if (now - rankedAt > RANK_EVERY) rank(now);
	const { matrix, eye } = camera, taken = [], areShown = isShown(LAYER);
	for (const sign of signs) {
		if (!areShown && sign.player.id !== follow.id) {
			sign.show(GONE);
			continue;
		}
		const [px, py, pz] = sign.player.at(now), x = px - eye[0], y = py + ABOVE - eye[1], z = pz - eye[2];
		const along = axis => matrix[axis] * x + matrix[4 + axis] * y + matrix[8 + axis] * z + matrix[12 + axis];
		const depth = along(3);
		const left = (along(0) / depth + 1) / 2 * innerWidth, top = (1 - along(1) / depth) / 2 * innerHeight;
		sign.show(depth > 0 ? sign.fit(left, top, taken) : GONE, left, top);
	}
}

function rank(now) {
	rankedAt = now;
	const { eye } = camera;
	for (const sign of signs) {
		const { id } = sign.player, [x, y, z] = sign.player.at(now);
		const away = Math.hypot(x - eye[0], y + ABOVE - eye[1], z - eye[2]) * (sign.shows === NAME ? STAY : 1);
		sign.rank = id === follow.id ? -1 : away;
	}
	signs.sort((a, b) => a.rank - b.rank);
}

/** Makes signs for who came, and takes away those of who left. */
function renew() {
	const old = new Map(signs.map(sign => [sign.player, sign]));
	signs = roster.players.map(player => old.get(player) ?? new Sign(player));
	const now = new Set(signs);
	for (const sign of old.values()) if (!now.has(sign)) sign.element.remove();
	for (const sign of signs) showFace(sign.element, sign.player);
	for (const sign of signs) sign.measure();
	rankedAt = -Infinity;
}

/** Runs only while somebody moves. */
function glide(now) {
	waiting = 0;
	if (!isPlaced) place(now);
	isPlaced = false;
	const isSeen = isShown(LAYER) || follow.id !== null;
	if (isSeen && roster.players.some(player => player.isGliding(now))) waiting = requestAnimationFrame(glide);
}

const wake = () => {
	waiting ||= requestAnimationFrame(glide);
};

function signAt(event, isFinger) {
	const slack = isFinger ? NEAR_FINGER : NEAR_MOUSE;
	let nearest, least = slack;
	for (const sign of signs) {
		if (!sign.shows) continue;
		const [left, top, right, bottom] = sign.box, { clientX: x, clientY: y } = event;
		const away = Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));
		if (away <= least) [nearest, least] = [sign, away];
	}
	return nearest;
}

// The names lie over the map but let everything through, so that dragging and zooming work on top of them too
function listenForClicks(canvas) {
	let down = null;
	canvas.addEventListener('pointerdown', event => {
		// A second finger means that none of them is a tap
		down = event.isPrimary && event.button === 0 ? [event.clientX, event.clientY] : null;
	});
	canvas.addEventListener('pointerup', event => {
		if (!down || Math.hypot(event.clientX - down[0], event.clientY - down[1]) > STILL) return;
		const sign = signAt(event, event.pointerType === 'touch');
		if (!sign) return;
		choose(sign.player.id);
		// Not a click on the map
		event.preventDefault();
	});
	canvas.addEventListener('pointermove', event => {
		if (!event.buttons) canvas.classList.toggle('on-name', signAt(event, false) !== undefined);
	});
}

/** Markers leave a click on a name alone. */
parts.claims.push((event, isFinger) => signAt(event, isFinger) !== undefined);

view.afterPicture.push(now => {
	camera = { matrix: view.matrix, eye: view.eye() };
	place(now);
	// Following moves the map and the names in the same frame, and once is enough
	isPlaced = waiting !== 0;
});
roster.listeners.push(isOther => {
	if (isOther) renew();
	wake();
});
follow.listeners.push(() => {
	for (const sign of signs) sign.element.classList.toggle('followed', sign.player.id === follow.id);
	rankedAt = -Infinity;
	wake();
});
listenForClicks(view.canvas);
listLayers('players', [LAYER], wake);
if (roster.players.length) renew();
view.touch();

// Points, lines and areas on the map. Loaded once there are any.
import { GROUND } from './city.js';
import { book } from './marker-book.js';
import { Card } from './marker-card.js';
import { isShown, listLayers } from './marker-layers.js';
import { MarkerPainter } from './marker-painter.js';
import { pick } from './marker-pick.js';
import { Signs } from './marker-signs.js';
import { panel } from './panel.js';
import { hasNameAt } from './players.js';
import { touch } from './redraw.js';
import './view.js';

/** A hand that moved further, or stayed longer, did not click. In points of the screen, and milliseconds. */
const STILL = 5, BRIEF = 500;
/** How far off a click may be. */
const MOUSE = 4, FINGER = 12;

const { canvas, gl } = view;
const painter = new MarkerPainter(gl), signs = new Signs(gl);
const card = new Card(), part = document.querySelector('#card');
/** Ids of layers whose lines and areas have to be made before they can be seen. */
const unmade = new Set();
let shownLayers = [], camera, hand, lastClick;

const middle = () => view.about.middle;
const groundAt = (x, z) => view.heightAt(x, z, GROUND);
const shapesShown = () => shownLayers.flatMap(({ markers }) => [...markers.values()].filter(marker => marker.shape));
const hasSomethingToSay = ({ label, detail }) => label || detail;

/** @param changes the layers that changed, and for each whether its lines or areas did. Null: everything */
function take(changes) {
	if (!changes) painter.keepOnly(new Set());
	for (const [id, haveShapes] of changes ?? [...book.layers.keys()].map(id => [id, true])) {
		const layer = book.layers.get(id);
		if (!layer) painter.drop(id);
		else if (haveShapes) unmade.add(id);
	}
	listLayers(book.layers.values(), showLayers);
	showLayers();
}

function showLayers() {
	shownLayers = [...book.layers.values()].filter(isShown).sort((a, b) => a.order - b.order);
	for (const layer of shownLayers) if (unmade.delete(layer.id)) painter.take(layer, middle(), groundAt);
	signs.take(shownLayers.flatMap(({ markers }) => [...markers.values()].filter(({ point }) => point)));
	refreshCard();
	touch();
}

function refreshCard() {
	const { marker } = card;
	if (!marker) return;
	const now = shownLayers.find(({ id }) => id === card.layer)?.markers.get(marker.id);
	if (!now) card.hide();
	else if (now !== marker) card.show(now, now.point ?? card.place);
}

function open(marker, place) {
	card.layer = shownLayers.find(({ markers }) => markers.get(marker.id) === marker).id;
	card.show(marker, marker.point ?? place);
	card.uncover(camera);
	touch();
}

/** What there is to show at a point of the screen. */
const findAt = (x, y, slack) => pick(x, y, slack, { signs: signs.shown, shapes: shapesShown(), camera, middle: middle(), canvas })
	.filter(hasSomethingToSay);

/** Returns whether there was anything. */
function click(x, y, slack) {
	const found = findAt(x, y, slack);
	if (!found.length) return false;
	// Another click on the same place shows the next one there
	const isAgain = lastClick && Math.hypot(lastClick[0] - x, lastClick[1] - y) < STILL;
	const next = isAgain ? found[(found.indexOf(card.marker) + 1) % found.length] : found[0];
	lastClick = [x, y];
	const ground = view.ground(x, y) ?? [camera.x, camera.z];
	open(next, [ground[0], camera.y, ground[1]]);
	return true;
}

canvas.addEventListener('pointerdown', event => {
	hand = event.isPrimary && event.button === 0 ? { x: event.clientX, y: event.clientY, since: event.timeStamp } : null;
});
canvas.addEventListener('pointerup', event => {
	if (!hand || !event.isPrimary) return;
	const isTouch = event.pointerType === 'touch', { x, y, since } = hand;
	hand = null;
	const moved = Math.hypot(event.clientX - x, event.clientY - y);
	if (hasNameAt(event, isTouch)) return;
	const isClick = moved < (isTouch ? STILL * 2 : STILL) && event.timeStamp - since < BRIEF;
	// The panel closes with any click that was for nobody
	if (isClick && click(x, y, isTouch ? FINGER : MOUSE)) event.preventDefault();
});
canvas.addEventListener('pointermove', event => {
	if (event.buttons || event.pointerType === 'touch' || !camera) return;
	const isOverPoint = pick(event.clientX, event.clientY, MOUSE, { signs: signs.shown, shapes: [], camera, middle: middle(),
		canvas }).some(hasSomethingToSay);
	canvas.style.cursor = isOverPoint ? 'pointer' : '';
});
addEventListener('keydown', event => {
	if (event.key !== 'Enter' || event.target.closest('button, a, input, textarea')) return;
	const x = innerWidth / 2, y = innerHeight / 2;
	const away = ({ sign: { box, labelBox } }) => {
		const [left, top, right, bottom] = box ?? labelBox;
		return Math.hypot((left + right) / 2 - x, (top + bottom) / 2 - y);
	};
	const [nearest] = signs.shown.filter(hasSomethingToSay).sort((a, b) => away(a) - away(b));
	if (nearest) open(nearest);
	else if (!click(x, y, MOUSE)) return;
	card.focus();
});

view.overlay = {
	draw(now, dt) {
		camera = now;
		if (!shownLayers.length) return;
		signs.place(camera, middle(), canvas, dt);
		painter.draw(camera, middle(), shownLayers.map(({ id }) => id), signs, card.marker);
		card.mark();
		if (card.move(camera, dt)) touch();
	},
};
// The marker that is open has a line around it
let wasOpen = false;
panel.listeners.push(open => {
	if (wasOpen || open === part) touch();
	wasOpen = open === part;
});
book.onChange = take;
take(null);

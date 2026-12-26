// Tells the coordinates under the mouse. Without a mouse, or while it is not on the map, those in the middle of the picture.
// A click on them copies them. A click on the map with the right button offers those of that place.
import { BOTTOM, GROUND } from './heights.js';
import './view.js';

/** No land is higher than this. */
const HIGHEST = 320;
/** So many looks along the line from the eye find the land it meets first, and so many more find where. */
const LOOKS = 200, CLOSER = 10;

/** How long it says that they are copied, in milliseconds. */
const SAID = 1500;
/** With the right button down the mouse turns the map. When it moved further than this, in pixels, it did not click. */
const STILL = 6;
/** Space between what is offered and the edge of the window. */
const EDGE = 12;

const button = document.querySelector('#where'), text = button.firstChild, spot = document.querySelector('#spot');
let mouse = null, waiting = 0, isSaying = 0, pressed = null;

/** The x and z of the land under a point of the window, also on hills. Buildings do not count. Null in the sky. */
function placeAt(clientX, clientY) {
	const ground = view.ground(clientX, clientY);
	if (!ground) return null;
	const eye = view.eye(), to = [ground[0], view.cam.y - BOTTOM, ground[1]];
	const at = share => eye.map((from, i) => from + (to[i] - from) * share);
	const shareAt = height => (height - BOTTOM - eye[1]) / (to[1] - eye[1]);
	const isInside = share => {
		const [x, y, z] = at(share);
		return y + BOTTOM < view.heightAt(x, z, GROUND);
	};
	let above = Math.max(0, shareAt(HIGHEST)), step = (shareAt(BOTTOM) - above) / LOOKS;
	for (let i = 0; i < LOOKS; i++, above += step) {
		if (!isInside(above + step)) continue;
		for (let j = 0; j < CLOSER; j++) {
			step /= 2;
			if (!isInside(above + step)) above += step;
		}
		const [x, , z] = at(above + step);
		return [x, z];
	}
	return ground;
}

const shown = () => (mouse && placeAt(...mouse) || [view.cam.x, view.cam.z]).map(Math.floor);

/** Copies x and z. `say` is told what came of it, and null when that has been there for long enough. */
async function copy(place, say) {
	const isCopied = await navigator.clipboard.writeText(place.join(' ')).then(() => true, () => false);
	clearTimeout(isSaying);
	say(isCopied ? 'Copied' : 'Not copied');
	isSaying = setTimeout(() => {
		isSaying = 0;
		say(null);
		tell();
	}, SAID);
}

/** Offers the coordinates of a place, right where it was clicked. */
function offer(x, y) {
	const place = placeAt(x, y)?.map(Math.floor);
	if (!place) return;
	// What was said about another place is over
	clearTimeout(isSaying);
	isSaying = 0;
	later();
	const [name, action] = spot.children;
	name.textContent = place.join(', ');
	action.textContent = 'Copy';
	spot.onclick = () => copy(place, said => {
		if (said) action.textContent = said;
		else spot.hidden = true;
	});
	spot.hidden = false;
	// Not over the edge of the window
	spot.style.left = `${Math.min(x, innerWidth - spot.offsetWidth - EDGE)}px`;
	spot.style.top = `${Math.min(y, innerHeight - spot.offsetHeight - EDGE)}px`;
}

function tell() {
	waiting = 0;
	if (isSaying && spot.hidden) return;
	const now = shown().join(', ');
	if (text.data !== now) text.data = now;
}

const later = () => {
	waiting ||= requestAnimationFrame(tell);
};

view.canvas.addEventListener('pointermove', event => {
	mouse = event.pointerType === 'mouse' ? [event.clientX, event.clientY] : null;
	later();
});
view.canvas.addEventListener('pointerleave', () => {
	mouse = null;
	later();
});
// Browsers let only pages with https copy
if (navigator.clipboard) {
	button.title = 'Copy';
	button.onclick = () => copy(shown(), said => {
		if (said) text.data = said;
	});
	view.canvas.addEventListener('pointerdown', event => {
		pressed = event.button === 2 ? [event.clientX, event.clientY] : null;
	});
	view.canvas.addEventListener('pointerup', event => {
		if (event.button !== 2 || !pressed || Math.hypot(event.clientX - pressed[0], event.clientY - pressed[1]) > STILL) return;
		offer(event.clientX, event.clientY);
	});
	const close = ({ target }) => {
		if (!spot.contains(target)) spot.hidden = true;
	};
	addEventListener('pointerdown', close, true);
	addEventListener('wheel', close, { capture: true, passive: true });
	addEventListener('keydown', event => {
		if (event.key !== 'Escape' || spot.hidden) return;
		spot.hidden = true;
		// The panel stays open
		event.stopPropagation();
	}, true);
} else {
	button.disabled = true;
}
view.afterPicture.push(later);
tell();
button.hidden = false;

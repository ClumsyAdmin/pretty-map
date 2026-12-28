// Tells the coordinates under the mouse. Without a mouse, or while it is not on the map, those in the middle of the picture.
// A click on them copies them. A click on the map with the right button offers those of that place.
import { canCopy, clear, copyFrom, tell } from './coordinates.js';
import { placeAt } from './land.js';
import './view.js';

/** With the right button down the mouse turns the map. When it moved further than this, in pixels, it did not click. */
const STILL = 6;
/** Space between what is offered and the edge of the window. */
const EDGE = 12;

const button = document.querySelector('#where'), spot = document.querySelector('#spot');
let mouse = null, waiting = 0, pressed = null;

const shown = () => (mouse && placeAt(...mouse) || [view.cam.x, view.cam.z]).map(Math.floor);

/** Offers the coordinates of a place, right where it was clicked. */
function offer(x, y) {
	const place = placeAt(x, y)?.map(Math.floor);
	if (!place) return;
	clear(spot);
	tell(spot, place);
	spot.onclick = async () => {
		if (await copyFrom(spot, place)) spot.hidden = true;
	};
	spot.hidden = false;
	// Not over the edge of the window
	spot.style.left = `${Math.min(x, innerWidth - spot.offsetWidth - EDGE)}px`;
	spot.style.top = `${Math.min(y, innerHeight - spot.offsetHeight - EDGE)}px`;
}

function renew() {
	waiting = 0;
	tell(button, shown());
}

const later = () => {
	waiting ||= requestAnimationFrame(renew);
};

view.canvas.addEventListener('pointermove', event => {
	mouse = event.pointerType === 'mouse' ? [event.clientX, event.clientY] : null;
	later();
});
view.canvas.addEventListener('pointerleave', () => {
	mouse = null;
	later();
});
if (canCopy) {
	clear(button);
	button.onclick = () => copyFrom(button, shown());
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
renew();
button.hidden = false;

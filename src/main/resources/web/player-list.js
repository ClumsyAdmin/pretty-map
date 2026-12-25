// The list of players. Choosing one follows them.
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { roster } from './roster.js';
import './view.js';

const part = document.querySelector('#players'), opener = part.querySelector('button');
const panel = part.querySelector('div'), search = panel.querySelector('input');
const list = panel.querySelector('ul'), nobody = panel.querySelector('p');
const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
const isPhone = matchMedia('(max-width: 600px)'), isTouched = matchMedia('(pointer: coarse)');
/** The rows by the id of their player. They stay when the list closes. */
const rows = new Map();

function open() {
	setOpen(true);
	// On a phone this would bring up the keyboard
	if (!isTouched.matches) search.focus();
}

function close() {
	setOpen(false);
	opener.focus();
}

function setOpen(isOpen) {
	panel.hidden = !isOpen;
	part.classList.toggle('open', isOpen);
	opener.setAttribute('aria-expanded', isOpen);
	if (isOpen) renew();
}

function rowFor(player) {
	const row = document.createElement('li'), button = document.createElement('button');
	button.type = 'button';
	button.append(player.name);
	button.onclick = () => {
		follow.toggle(player.id);
		if (isPhone.matches) close();
	};
	row.append(button);
	return row;
}

function renew() {
	if (panel.hidden) return;
	const players = [...roster.players].sort((a, b) => byName.compare(a.name, b.name));
	const here = new Set(players.map(player => player.id));
	for (const [id, row] of rows) {
		if (here.has(id)) continue;
		row.remove();
		rows.delete(id);
	}
	players.forEach((player, i) => {
		if (!rows.has(player.id)) rows.set(player.id, rowFor(player));
		const row = rows.get(player.id);
		showFace(row.firstChild, player);
		// Rows that are in their place are left alone, so that the list keeps its focus and does not jump
		if (list.children[i] !== row) list.insertBefore(row, list.children[i] ?? null);
	});
	mark();
	filter();
}

function mark() {
	for (const [id, row] of rows) row.firstChild.setAttribute('aria-pressed', id === follow.id);
}

function filter() {
	const wanted = search.value.trim().toLowerCase();
	for (const row of rows.values()) row.hidden = !row.textContent.toLowerCase().includes(wanted);
	nobody.hidden = shown().length > 0;
}

const shown = () => [...list.children].filter(row => !row.hidden).map(row => row.firstChild);

/** The arrow keys go through the list, from the search to the last row and back. */
function step(event) {
	const steps = { ArrowDown: 1, ArrowUp: -1 }[event.key];
	if (!steps) return;
	// Otherwise the map would move too
	event.stopPropagation();
	event.preventDefault();
	const stops = [search, ...shown()];
	stops[Math.max(0, stops.indexOf(document.activeElement) + steps)]?.focus();
}

opener.onclick = () => (panel.hidden ? open() : close());
search.oninput = filter;
search.onkeydown = event => {
	if (event.key === 'Enter') shown()[0]?.click();
};
panel.addEventListener('keydown', step);
addEventListener('keydown', event => {
	if (event.key !== 'Escape') return;
	if (follow.id !== null) follow.stop();
	else if (!panel.hidden) close();
});
roster.listeners.push(isOther => {
	if (isOther) renew();
});
follow.listeners.push(mark);
part.hidden = !view.about.players;

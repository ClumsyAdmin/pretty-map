// The list of players. Choosing one follows them.
import { showFace } from './faces.js';
import { follow } from './follow.js';
import { panel } from './panel.js';
import { roster } from './roster.js';
import './view.js';

const part = document.querySelector('#players');
const list = part.querySelector('ul'), nobody = part.querySelector('p');
const byName = new Intl.Collator(undefined, { numeric: true, sensitivity: 'base' });
const isPhone = matchMedia('(max-width: 600px)');
/** The rows by the id of their player. They stay when the list closes. */
const rows = new Map();

function rowFor(player) {
	const row = document.createElement('li'), button = document.createElement('button');
	button.type = 'button';
	button.append(player.name);
	button.onclick = () => {
		follow.toggle(player.id);
		if (isPhone.matches) panel.close();
	};
	row.append(button);
	return row;
}

function renew() {
	if (part.hidden) return;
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
	nobody.hidden = players.length > 0;
	mark();
}

function mark() {
	for (const [id, row] of rows) row.firstChild.setAttribute('aria-pressed', id === follow.id);
}

panel.listeners.push(open => {
	if (open === part) renew();
});
roster.listeners.push(isOther => {
	if (isOther) renew();
});
follow.listeners.push(mark);
panel.offer(part, view.about.players);
// The buttons come together, so that none of them moves
document.querySelector('#panel').hidden = false;

// What the panel says about one thing that was clicked: a marker, a place, or what modules put there.
//
// Whoever shows something hands over itself, as { closed(next) }. That is called when the card closes, or says something
// about somebody else's thing. `next` is what is open instead, or null.
import { canCopy, clear, copyFrom, tell } from './coordinates.js';
import { panel } from './panel.js';

const box = document.querySelector('#card'), name = box.querySelector('strong'), detail = box.querySelector('p');
const place = box.querySelector('#place');
let owner = null, numbers = null;

export const card = {
	isOf: who => owner === who,

	/**
	 * @param title  a text, or a list of nodes
	 * @param more   nodes, or null
	 * @param where  the coordinates to be shown and copied, or null
	 */
	show(who, title, more, where) {
		const last = owner;
		owner = who;
		if (last && last !== who) last.closed(box);
		name.replaceChildren(...[title].flat());
		detail.replaceChildren(...more ? [more] : []);
		detail.hidden = !more;
		clear(place);
		this.move(who, where);
		panel.open(box);
	},

	/** Shows other coordinates. */
	move(who, where) {
		if (who !== owner) return;
		numbers = where?.map(Math.floor);
		place.hidden = !where;
		if (where) tell(place, numbers);
	},

	hide(who) {
		if (who === owner) panel.close();
	},

	focus: () => box.focus({ preventScroll: true }),
};

panel.listeners.push(open => {
	if (open === box || !owner) return;
	const last = owner;
	owner = null;
	last.closed(open);
});
box.querySelector('#close').onclick = () => panel.close();
place.disabled = !canCopy;
place.onclick = () => copyFrom(place, numbers);

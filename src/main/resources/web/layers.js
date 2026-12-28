// The list of layers, to switch each on and off: those of the markers, and of modules. The browser remembers what was chosen.
import { forGood } from './keep.js';
import { panel } from './panel.js';

const KEY = 'layers';
const list = document.querySelector('#layers');
/** What each part of the page has in the list, by the name of that part. */
const groups = new Map();

const chosen = (() => {
	try {
		return JSON.parse(forGood.get(KEY)) ?? {};
	} catch {
		return {};
	}
})();

export const isShown = ({ id, shown }) => chosen[id] ?? shown;

/** Switches one on or off, for good. */
export function toggle(layer) {
	chosen[layer.id] = !isShown(layer);
	forGood.set(KEY, JSON.stringify(chosen));
}

/**
 * Lists the layers of a part of the page, in their order. `onSwitch` is called after a click on any of them. The element
 * `beside` of a layer stands at the free end of its row. One with a `row` is not switched here: that element stands in the list.
 */
export function listLayers(group, layers, onSwitch) {
	groups.set(group, [...layers].map(layer => ({ layer, onSwitch })));
	const sorted = [...groups.values()].flat()
		.sort(({ layer: a }, { layer: b }) => a.order - b.order || a.name.localeCompare(b.name));
	const buttons = new Map([...list.children].map(button => [button.dataset.id, button]));
	const wanted = sorted.map(({ layer, onSwitch }) => {
		if (layer.row) return layer.row;
		// The same button stays, or the keyboard would lose its place in the list with every change
		const button = buttons.get(layer.id) ?? document.createElement('button');
		button.type = 'button';
		button.dataset.id = layer.id;
		if (button.textContent !== layer.name) button.textContent = layer.name;
		button.setAttribute('aria-pressed', isShown(layer));
		button.onclick = () => {
			toggle(layer);
			button.setAttribute('aria-pressed', isShown(layer));
			onSwitch();
		};
		return layer.beside ? [button, layer.beside] : button;
	}).flat();
	if (wanted.length !== list.children.length || wanted.some((button, i) => list.children[i] !== button)) {
		list.replaceChildren(...wanted);
	}
	panel.offer(list, wanted.length > 0);
}

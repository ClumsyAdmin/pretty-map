// The list of layers, to switch each on and off. The browser remembers what was chosen.
import { panel } from './panel.js';

const KEY = 'layers';
const list = document.querySelector('#layers');

const chosen = (() => {
	try {
		return JSON.parse(localStorage.getItem(KEY)) ?? {};
	} catch {
		return {};
	}
})();

export const isShown = ({ id, shown }) => chosen[id] ?? shown;

/** Lists the layers in their order. `onSwitch` is called after a click on any of them. */
export function listLayers(layers, onSwitch) {
	const sorted = [...layers].sort((a, b) => a.order - b.order || a.name.localeCompare(b.name));
	const buttons = new Map([...list.children].map(button => [button.dataset.id, button]));
	const wanted = sorted.map(layer => {
		// The same button stays, or the keyboard would lose its place in the list with every change
		const button = buttons.get(layer.id) ?? document.createElement('button');
		button.type = 'button';
		button.dataset.id = layer.id;
		if (button.textContent !== layer.name) button.textContent = layer.name;
		button.setAttribute('aria-pressed', isShown(layer));
		button.onclick = () => {
			chosen[layer.id] = !isShown(layer);
			localStorage.setItem(KEY, JSON.stringify(chosen));
			button.setAttribute('aria-pressed', isShown(layer));
			onSwitch();
		};
		return button;
	});
	if (wanted.length !== list.children.length || wanted.some((button, i) => list.children[i] !== button)) {
		list.replaceChildren(...wanted);
	}
	panel.offer(list, wanted.length > 0);
}

// The worlds on the map: how each kind looks, how addresses name them, and the switch between them.

/** The colour of the sky and of what is far away, and the light on everything. */
export const LOOKS = {
	land: { sky: [.663, .804, .918], light: [1, 1, 1] },
	roofed: { sky: [.176, .055, .05], light: [1, .84, .76] },
	floating: { sky: [.063, .05, .098], light: [.9, .88, 1] },
};

/** What an address says: #x,z,distance,pitch,turn on the first world, and #world/x,z,... on any other. */
export function readAddress(worlds, hash = location.hash) {
	const text = hash.slice(1), slash = text.indexOf('/');
	const isWorld = slash >= 0 || !text.includes(','), name = isWorld ? text.slice(0, slash < 0 ? undefined : slash) : '';
	const numbers = (isWorld ? slash < 0 ? '' : text.slice(slash + 1) : text).split(',').map(Number);
	const world = name ? worlds.find(({ id }) => id === name) : worlds[0];
	const isPlace = world && numbers.length > 2 && numbers.every(Number.isFinite);
	return { world: world ?? worlds[0], place: isPlace ? numbers : null };
}

/** The other way round. The first world needs no name, so that addresses stay short, and those from before still work. */
export const addressOf = (worlds, id, numbers) => `#${id === worlds[0].id ? '' : `${id}/`}${numbers.map(Math.round)}`;

/** Fills the list of worlds. Returns a function that marks the open one. */
export function listWorlds(worlds, onChoose) {
	const list = document.querySelector('#worlds');
	const links = worlds.map(({ id, name }) => {
		const link = document.createElement('a');
		// A link, so that a world can be opened in a tab of its own
		link.href = `#${id}`;
		link.textContent = name;
		link.onclick = event => {
			if (event.metaKey || event.ctrlKey || event.shiftKey) return;
			event.preventDefault();
			onChoose(id);
		};
		return link;
	});
	list.replaceChildren(...links);
	document.querySelector('[aria-controls=worlds]').hidden = worlds.length < 2;
	return id => links.forEach((link, i) => {
		if (worlds[i].id === id) link.setAttribute('aria-current', 'true');
		else link.removeAttribute('aria-current');
	});
}

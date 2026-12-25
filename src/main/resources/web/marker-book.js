// The markers of the open world, as the server tells them. Drawing them is loaded only once there are any.

const LATER = 5000;
/** What markers.js is made of. Sent for at once, not one after the other. */
const PARTS = ['card', 'ground', 'layers', 'painter', 'pick', 'shaders', 'shapes', 'sheet', 'signs', 'text'].map(name => `marker-${name}`);

export const book = {
	/** By id: { id, name, order, shown, markers }, with the markers by their id. */
	layers: new Map(),
	/** Called with the layers that changed: for each, whether lines or areas did. Null: everything is different. */
	onChange: () => {},
};

/** Follows the markers of one world. `hear` takes what the server says, one after the other. */
export function followMarkers(world) {
	let version = 0, isLoading = false, isOver = false;
	const waiting = [];

	function hear(news) {
		if (isLoading) waiting.push(news);
		else if (news.to === version) return;
		else if (news.layers && news.from === version) take(news);
		else load();
	}

	async function load() {
		isLoading = true;
		const all = await fetchAll(world);
		if (isOver) return;
		isLoading = false;
		if (!all) return void setTimeout(() => isOver || load(), LATER);
		book.layers.clear();
		take(all, true);
		// What was said in the meantime may be in there already
		for (const news of waiting.splice(0)) if (news.to > version) hear(news);
	}

	function take(news, isAll) {
		const changes = apply(news);
		version = news.to;
		if (book.layers.size) loadDrawing();
		book.onChange(isAll ? null : changes);
	}

	return {
		hear,
		stop() {
			isOver = true;
			book.layers.clear();
			book.onChange(null);
		},
	};
}

function loadDrawing() {
	for (const name of [...PARTS, 'triangles', 'markers']) import(`./${name}.js`);
}

async function fetchAll(world) {
	try {
		const answer = await fetch(`markers.json?world=${world}`);
		return answer.ok ? await new Response(answer.body.pipeThrough(new DecompressionStream('gzip'))).json() : null;
	} catch {
		return null;
	}
}

function apply({ goneLayers, layers }) {
	const changes = new Map(goneLayers.map(id => [id, true]));
	for (const id of goneLayers) book.layers.delete(id);
	for (const { id, name, order, shown, gone, put } of layers) {
		const layer = book.layers.get(id) ?? { id, markers: new Map() };
		Object.assign(layer, { name, order, shown });
		const before = [...gone, ...put.map(marker => marker.id)].map(key => layer.markers.get(key));
		for (const key of gone) layer.markers.delete(key);
		for (const marker of put) {
			// A point that moved stays in the picture without fading in again
			marker.sign = layer.markers.get(marker.id)?.sign;
			layer.markers.set(marker.id, marker);
		}
		if (layer.markers.size) book.layers.set(id, layer);
		else book.layers.delete(id);
		const haveShapes = [...before, ...put].some(marker => marker && !marker.point);
		changes.set(id, changes.get(id) || haveShapes);
	}
	return changes;
}

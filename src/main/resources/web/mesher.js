// Runs beside the page: fetches one file of the map and turns its four pieces into faces for the graphics chip.
import { BlockShapes } from './block-shapes.js';
import { meshBlocks } from './mesh-blocks.js';
import { meshCells } from './mesh-cells.js';
import { meshGround } from './mesh-ground.js';
import { tableOf } from './quad-table.js';

const HEAD = 16;
let showShapes, shapes = new Promise(resolve => {
	showShapes = resolve;
});

/**
 * Takes { shapes, needsTable }: the packed shapes, and whether to answer with the table for the graphics chip.
 * And takes { ids, kind, url }: the names of the four pieces of a file, null for those nobody needs.
 */
onmessage = async ({ data: message }) => {
	if (message.shapes) {
		const about = await new Response(unzip(message.shapes)).json();
		if (message.needsTable) postMessage({ table: tableOf(about.quads), tints: about.tints });
		const known = new BlockShapes(about);
		showShapes(known);
		shapes = known;
		return;
	}
	const left = new Set(message.ids.filter(Boolean));
	let size = 0, times = [0, 0];
	try {
		const file = await load(message.url);
		({ size, times } = file);
		const lengths = new Uint32Array(file.bytes.slice(0, HEAD).buffer);
		let from = HEAD;
		for (let i = 0; i < 4; i++) {
			const bytes = file.bytes.subarray(from, from += lengths[i]), id = message.ids[i];
			if (!id || !lengths[i]) continue;
			const known = message.kind === 'near' && await shapes;
			const start = performance.now(), mesh = build(message.kind, bytes, known);
			left.delete(id);
			postMessage({ id, ms: performance.now() - start, ...mesh }, [mesh.solid.buffer, mesh.clear.buffer]);
		}
	} catch (error) {
		console.warn(error);
	}
	// Every piece that was asked for gets an answer
	for (const id of left) postMessage({ id, error: 'nothing there' });
	postMessage({ done: true, size, times });
};

function build(kind, bytes, shapes) {
	if (kind === 'far') return meshGround(bytes);
	return kind === 'cells' ? meshCells(bytes) : meshBlocks(bytes, shapes);
}

async function load(url) {
	const start = performance.now(), answer = await fetch(url);
	if (!answer.ok) throw new Error(url);
	const packed = await answer.arrayBuffer(), fetched = performance.now();
	const bytes = new Uint8Array(await new Response(unzip(packed)).arrayBuffer());
	return { size: packed.byteLength, bytes, times: [fetched - start, performance.now() - fetched] };
}

const unzip = packed => new Blob([packed]).stream().pipeThrough(new DecompressionStream('gzip'));

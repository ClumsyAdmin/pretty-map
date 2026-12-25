// Runs beside the page: fetches one file of the map and turns its four pieces into faces for the graphics chip.
import { BlockShapes, ShapeTables } from './block-shapes.js';
import { free } from './free.js';
import { meshBlocks } from './mesh-blocks.js';
import { meshCells } from './mesh-cells.js';
import { meshGround } from './mesh-ground.js';
import { tableOf } from './quad-table.js';

const HEAD = 16;
/** What is known about blocks, or a promise of it. */
let shapes, showShapes;
expectShapes();

/**
 * Takes { expectShapes }: other shapes will come, and real blocks have to wait for them.
 * Takes { shapes }: reads the packed shapes for all workers, and answers with the tables for them and the graphics chip.
 * Takes { tables }: those tables, worked out by another worker.
 * And takes { ids, kind, url }: the names of the four pieces of a file, null for those nobody needs.
 */
onmessage = async ({ data: message }) => {
	if (message.expectShapes) return expectShapes();
	if (message.shapes) {
		const about = await new Response(unzip(message.shapes)).json();
		const tables = new ShapeTables(about), table = tableOf(about.quads);
		postMessage({ tables: { ...tables }, table, tints: about.tints }, [table.buffer]);
		learn(tables);
		return;
	}
	if (message.tables) return learn(message.tables);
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
		free(file.bytes);
	} catch (error) {
		console.warn(error);
	}
	// Every piece that was asked for gets an answer
	for (const id of left) postMessage({ id, error: 'nothing there' });
	postMessage({ done: true, size, times });
};

function expectShapes() {
	// Who waits already goes on waiting for the same promise
	if (shapes instanceof Promise) return;
	shapes = new Promise(resolve => {
		showShapes = resolve;
	});
}

function learn(tables) {
	const known = new BlockShapes(tables);
	showShapes(known);
	shapes = known;
}

function build(kind, bytes, shapes) {
	if (kind === 'far') return meshGround(bytes);
	return kind === 'cells' ? meshCells(bytes) : meshBlocks(bytes, shapes);
}

async function load(url) {
	const start = performance.now(), answer = await fetch(url);
	if (!answer.ok) throw new Error(url);
	const packed = await answer.arrayBuffer(), fetched = performance.now();
	const bytes = new Uint8Array(await new Response(unzip(packed)).arrayBuffer());
	const size = packed.byteLength;
	free(packed);
	return { size, bytes, times: [fetched - start, performance.now() - fetched] };
}

const unzip = packed => new Blob([packed]).stream().pipeThrough(new DecompressionStream('gzip'));

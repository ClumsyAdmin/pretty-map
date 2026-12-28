// Runs beside the page: fetches one file of the map and turns its four pieces into faces for the graphics chip.
import { BlockShapes, goesOn, ShapeTables } from './block-shapes.js';
import { load, loadChange } from './file.js';
import { free } from './free.js';
import { meshBlocks } from './mesh-blocks.js';
import { meshCells } from './mesh-cells.js';
import { meshGround } from './mesh-ground.js';
import { tableOf } from './quad-table.js';
import { widen } from './runs.js';
// Others use these. Named here as well, so that browsers ask for them together with the others
import './mesh-parts.js';
import './piece.js';

const HEAD = 16;
/** What is known about blocks, or a promise of it. */
let shapes, showShapes;
/** Those that this worker has read last. */
let read;
expectShapes();

/**
 * Takes { expectShapes }: other shapes will come, and real blocks have to wait for them.
 * Takes { shapes }: reads the shapes for all workers, and answers with the tables for them and the graphics chip.
 * Takes { tables }: those tables, worked out by another worker.
 * And takes { ids, kind, url, base }: the names of the four pieces of a file, null for those nobody needs, where the file
 * is, and where it was when it was loaded before, if it was. `packed` is the file itself when the page has it already.
 */
onmessage = async ({ data: message }) => {
	if (message.expectShapes) return expectShapes();
	if (message.shapes) {
		const about = JSON.parse(new TextDecoder().decode(message.shapes));
		const tables = new ShapeTables(about), table = tableOf(about.quads);
		postMessage({ tables: { ...tables }, table, tints: about.tints, isOther: !!read && !goesOn(read, tables) }, [table.buffer]);
		read = tables;
		learn(tables);
		return;
	}
	if (message.tables) return learn(message.tables);
	const left = new Set(message.ids.filter(Boolean));
	let size = 0, times = [0, 0], isLost = false;
	try {
		const file = await (message.base
			? loadChange(message.url, message.base, message.kind === 'far' ? undefined : widen) : load(message.url, message.packed));
		({ size, times } = file);
		const lengths = new Uint32Array(file.bytes.slice(0, HEAD).buffer);
		let from = HEAD;
		for (let i = 0; i < 4; i++) {
			const bytes = file.bytes.subarray(from, from += lengths[i]), id = message.ids[i];
			if (!id || !lengths[i]) continue;
			const known = message.kind === 'near' && await shapes;
			const start = performance.now(), mesh = build(message.kind, bytes, known);
			left.delete(id);
			postMessage({ id, ms: performance.now() - start, ...mesh },
				[mesh.solid, mesh.clear, mesh.skin, mesh.biomes?.picture].filter(Boolean).map(({ buffer }) => buffer));
		}
		// One that changed is remembered: it is likely to change again
		if (!message.base) free(file.bytes);
	} catch (error) {
		console.warn(error);
		isLost = true;
	}
	// Every piece that was asked for gets an answer
	for (const id of left) postMessage({ id, error: 'nothing there', isLost });
	postMessage({ done: true, size, times, url: message.url });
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

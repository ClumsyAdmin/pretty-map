// Runs beside the page: fetches one file of the map and turns its four pieces into faces for the graphics chip.
import { BlockShapes } from './block-shapes.js';
import { load } from './file.js';
import { meshBlocks } from './mesh-blocks.js';
import { meshCells } from './mesh-cells.js';
import { meshGround } from './mesh-ground.js';

const HEAD = 16;
let shapes;

/**
 * Takes { shapes } once, and then { ids, kind, url, base }: the names of the four pieces, null for those nobody needs,
 * where the file is, and where the browser has an older version of it, if anywhere.
 */
onmessage = async ({ data: message }) => {
	if (message.shapes) {
		shapes = new BlockShapes(message.shapes);
		return;
	}
	const left = new Set(message.ids.filter(Boolean));
	let size = 0, times = [0, 0], kept;
	try {
		const file = await load(message.url, message.base);
		({ size, times, kept } = file);
		const lengths = new Uint32Array(file.bytes.slice(0, HEAD).buffer);
		let from = HEAD;
		for (let i = 0; i < 4; i++) {
			const bytes = file.bytes.subarray(from, from += lengths[i]), id = message.ids[i];
			if (!id || !lengths[i]) continue;
			const start = performance.now(), mesh = build(message.kind, bytes);
			left.delete(id);
			postMessage({ id, ms: performance.now() - start, ...mesh }, [mesh.solid.buffer, mesh.clear.buffer]);
		}
	} catch (error) {
		console.warn(error);
	}
	// Every piece that was asked for gets an answer
	for (const id of left) postMessage({ id, error: 'nothing there' });
	postMessage({ done: true, size, times, url: message.url, kept });
};

function build(kind, bytes) {
	if (kind === 'far') return meshGround(bytes);
	return kind === 'cells' ? meshCells(bytes) : meshBlocks(bytes, shapes);
}

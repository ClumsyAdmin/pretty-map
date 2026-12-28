// Reads with the scripts of the page what the server wrote. PageReadsTest starts it, with the folder of the files.
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { follow } from '../../main/resources/web/file.js';
import { readCells } from '../../main/resources/web/piece.js';
import { widen } from '../../main/resources/web/runs.js';

const folder = process.argv[2], read = name => new Uint8Array(readFileSync(join(folder, name)));
const names = end => readdirSync(folder).filter(name => name.endsWith(end)).map(name => name.slice(0, -end.length));
const same = (one, other, what) => assert.ok(Buffer.from(one.buffer, one.byteOffset, one.byteLength)
	.equals(Buffer.from(other.buffer, other.byteOffset, other.byteLength)), what);

/** The pieces of a file, without those that are empty. */
function piecesOf(file) {
	const lengths = new DataView(file.buffer, file.byteOffset);
	let at = 16;
	return [0, 1, 2, 3].map(i => file.subarray(at, at += lengths.getInt32(i * 4, true))).filter(piece => piece.length);
}

const files = names('.dense');
for (const name of files) {
	const plain = read(`${name}.plain`), dense = read(`${name}.dense`);
	same(widen(dense), plain, `${name}: the same bytes as the server`);
	const others = piecesOf(plain);
	piecesOf(dense).forEach((piece, i) => {
		const one = readCells(piece), other = readCells(others[i]);
		assert.deepEqual([one.lowest, one.height], [other.lowest, other.height], `${name}: how high it is`);
		same(one.cells, other.cells, `${name}: the blocks`);
		same(piece.subarray(one.end), others[i].subarray(other.end), `${name}: what comes after them`);
	});
}

const changes = names('.steps');
for (const name of changes) {
	const old = read(`${name}.old`), steps = read(`${name}.steps`);
	same(follow(old, steps), read(`${name}.now`), `${name}: the new version`);
	const other = old.map(byte => byte ^ 1);
	assert.equal(follow(other, steps), null, `${name}: another old version is noticed`);
}
console.log(`${files.length} files, ${changes.length} changes`);

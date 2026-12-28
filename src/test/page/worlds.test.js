// What addresses say. LinkPreviewsTest reads the same list, as chats have to show the place that the page opens.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { addressOf, readAddress } from '../../main/resources/web/worlds.js';

const ADDRESSES = JSON.parse(readFileSync(new URL('addresses.json', import.meta.url), 'utf8'));
const WORLDS = [{ id: 'overworld' }, { id: 'the_end' }];
const read = (search, hash = '') => {
	const { world, place } = readAddress(WORLDS, { hash, search });
	return [world.id, place?.slice(0, 3) ?? null];
};

test('addresses name a world and a place', () => {
	for (const { at, world, place } of ADDRESSES) {
		assert.deepEqual(read(`?at=${at}`), [world, place], at);
		assert.deepEqual(read('', `#${at}`), [world, place], `older links: ${at}`);
	}
});

test('what makes no sense opens the first world as usual', () => {
	for (const at of ['nowhere/1,2,300', 'the_en', '1,2', '1,x,300', '%F0%9F%8C%8D']) assert.deepEqual(read(`?at=${at}`), ['overworld', null], at);
});

test('the page reads what it writes, and keeps what others wrote', () => {
	globalThis.location = { search: '?ref=forum&at=1,2,3' };
	for (const { id } of WORLDS) {
		const address = addressOf(WORLDS, id, [12.4, -34.6, 500, 60, -20]);
		assert.ok(address.startsWith('?ref=forum&at='), address);
		assert.deepEqual(read(address), [id, [12, -35, 500]]);
	}
	delete globalThis.location;
});

// Fetches files of the map. Of a file that changed only the differences come, when the browser still has an older one.
// docs/map-format.md describes them.
const MARK = 'LM-STEPS', HEAD = MARK.length;

const versionOf = url => new URL(url).searchParams.get('v');

/**
 * Returns { bytes, size, times, kept }: the unpacked file, how many bytes came, how long fetching and unpacking took,
 * and the address under which the browser keeps the whole file now, if it does.
 * @param base the address under which it keeps an older version, if any
 */
export async function load(url, base) {
	const start = performance.now(), old = base && await kept(base);
	const address = old ? `${url}&from=${versionOf(base)}` : url;
	const packed = await get(address), fetched = performance.now(), answer = await unpack(packed);
	const isWhole = !readMark(answer), bytes = isWhole ? answer : follow(old, answer);
	if (!bytes) return load(url);
	return { bytes, size: packed.byteLength, times: [fetched - start, performance.now() - fetched],
		kept: isWhole ? address : undefined };
}

async function get(url) {
	const answer = await fetch(url);
	if (!answer.ok) throw new Error(url);
	return answer.arrayBuffer();
}

/** What the browser has, without asking the server. Null when it is gone. */
async function kept(url) {
	try {
		const answer = await fetch(url, { cache: 'only-if-cached', mode: 'same-origin' });
		return answer.ok ? await unpack(await answer.arrayBuffer()) : null;
	} catch {
		return null;
	}
}

async function unpack(packed) {
	const stream = new Blob([packed]).stream().pipeThrough(new DecompressionStream('gzip'));
	return new Uint8Array(await new Response(stream).arrayBuffer());
}

const readMark = bytes => bytes.length > HEAD && String.fromCharCode(...bytes.subarray(0, HEAD)) === MARK;

/** Goes from an old version to the new one. Null when something does not add up. */
export function follow(old, steps) {
	const view = new DataView(steps.buffer, steps.byteOffset);
	let at = HEAD + 4, now = old, sum;
	for (let left = view.getInt32(HEAD, true); left > 0; left--) {
		const length = view.getInt32(at, true), end = at + 12 + view.getInt32(at + 8, true);
		sum = view.getInt32(at + 4, true);
		now = step(now, steps.subarray(at + 12, end), length);
		at = end;
	}
	return crc(now) === sum ? now : null;
}

/** New bytes and copies out of the old version by turns, until the new one is complete. */
function step(old, steps, length) {
	const now = new Uint8Array(length);
	let at = 0, to = 0, from = 0;
	const number = () => {
		let value = 0;
		for (let shift = 0; ; shift += 7) {
			const byte = steps[at++];
			value |= (byte & 127) << shift;
			if (!(byte & 128)) return value;
		}
	};
	while (to < length && at < steps.length) {
		const fresh = number();
		now.set(steps.subarray(at, at += fresh), to);
		to += fresh;
		const copied = number();
		if (!copied) continue;
		const move = number();
		from += move >>> 1 ^ -(move & 1);
		now.set(old.subarray(from, from += copied), to);
		to += copied;
	}
	return now;
}

let table;

function crc(bytes) {
	table ??= Int32Array.from({ length: 256 }, (_, i) => {
		for (let bit = 0; bit < 8; bit++) i = i & 1 ? i >>> 1 ^ 0xedb88320 : i >>> 1;
		return i;
	});
	let sum = -1;
	for (let i = 0; i < bytes.length; i++) sum = sum >>> 8 ^ table[(sum ^ bytes[i]) & 255];
	return ~sum;
}

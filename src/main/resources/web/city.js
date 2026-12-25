// What the server knows about the city: its place, the shapes of blocks, which files there are, and how high it is.
import { load } from './file.js';
import { readAddress } from './worlds.js';

const LEVELS = 7;
/** Heights in tops.gz are halved to fit into a byte, and counted from the bottom of the world. */
const BOTTOM = -64;
const SPOT_BITS = 3; // one height per 8 x 8 blocks

export const ROOFS = 0, GROUND = 1;

const json = async url => (await ask(url)).json();

/** The first time, the answers index.html asked for early; from then on, new ones. */
function ask(url) {
	const answer = early[url] ?? fetch(url);
	delete early[url];
	return answer;
}

/** Null when there is no such file. */
async function unzip(url) {
	const answer = await ask(url);
	return answer.ok && new Response(answer.body.pipeThrough(new DecompressionStream('gzip')));
}

// A world has no files yet when it has only just come onto the map
const loadList = async ({ folder }) => (await unzip(`data/${folder}list.gz`) || new Response('{}')).json();
const loadTops = async ({ folder, size }) =>
	new Uint8Array(await (await unzip(`data/${folder}tops.gz`) || new Response(new Uint8Array(size * size * 2))).arrayBuffer());
const loadShapes = version => Promise.all([
	unzip(`data/shapes.json.gz?v=${version}`).then(answer => answer.json()),
	unzip(`data/textures.gz?v=${version}`).then(answer => answer.arrayBuffer()),
]);
const shapesAddresses = version => ['shapes.json.gz', 'textures.gz'].map(name =>
	new URL(`data/${name}?v=${version}`, location).href);

/** Every file of the list as [level, x, z, which of its four pieces there are, version]. */
function* filesIn(list) {
	for (const [level, numbers] of Object.entries(list)) {
		if (level === 'version') continue;
		for (let i = 0; i < numbers.length; i += 4) yield [+level, ...numbers.slice(i, i + 4)];
	}
}

/** Starts as soon as this file is here, while the rest of the page is still on its way. */
const start = loadAbout().then(async ({ worlds, ...about }) => {
	const { world } = readAddress(worlds);
	const [[shapes, textures], list, tops] = await Promise.all([loadShapes(about.shapes), loadList(world), loadTops(world)]);
	return { worlds, about, shapes, textures, world, list, tops };
});

/** While the server is starting there is no world on the map yet. */
async function loadAbout() {
	for (;;) {
		const about = await json('map.json');
		if (about.worlds.length) return about;
		await new Promise(resolve => setTimeout(resolve, 1000));
	}
}

export class City {
	#pieces;
	#versions;
	/** Where the browser keeps a whole file, by its address without a version. */
	#kept = new Map();
	/** The highest version of any file that this page has heard of. */
	version;

	static async load() {
		const city = new City(), { world, list, tops, ...rest } = await start;
		Object.assign(city, rest);
		shapesAddresses(city.about.shapes).forEach(url => city.keep(url));
		city.show({ world, list, tops });
		return city;
	}

	/** Fetches what `show` needs to go over to another world. The shapes are the same for all, but may have grown. */
	async fetch(world) {
		const [{ shapes }, list, tops] = await Promise.all([json('map.json'), loadList(world), loadTops(world)]);
		return { world, shapes, list, tops };
	}

	show({ world, list, tops }) {
		/** What the server says about the open world: where it lies, and what kind it is. */
		this.about = { ...this.about, ...world };
		this.tops = tops;
		this.#pieces = Array.from({ length: LEVELS }, () => new Map());
		this.#versions = new Map();
		this.version = list.version ?? 0;
		for (const file of filesIn(list)) this.note(file);
	}

	note([level, x, z, pieces, version]) {
		this.#pieces[level].set(`${x}_${z}`, pieces);
		this.#versions.set(`${level}/${x}_${z}`, version);
	}

	/** Notes that the browser has the whole file under this address now. */
	keep(url) {
		this.#kept.set(url.split('?')[0], url);
	}

	/** Under which address it has some version of a file. */
	kept(url) {
		return this.#kept.get(url.split('?')[0]);
	}

	/** Whether there is a piece at this place. Four neighbours share a file, which has one bit for each. */
	has(level, x, z) {
		return (this.#pieces[level].get(`${x >> 1}_${z >> 1}`) >> (x & 1 | (z & 1) << 1) & 1) === 1;
	}

	/** The places of all pieces of a level. */
	places(level) {
		return [...this.#pieces[level]].flatMap(([place, pieces]) => {
			const [x, z] = place.split('_').map(Number);
			return [0, 1, 2, 3].filter(i => pieces >> i & 1).map(i => [x * 2 + (i & 1), z * 2 + (i >> 1)]);
		});
	}

	/** The version is part of the address, so browsers keep a file until it changes. */
	address(level, x, z) {
		return new URL(`data/${this.about.folder}${level}/${x}_${z}.gz?v=${this.#versions.get(`${level}/${x}_${z}`)}`, location).href;
	}

	/** Only what is new, when there was a version before. */
	async #load(url) {
		const { bytes, kept } = await load(url, this.kept(url));
		if (kept) this.keep(kept);
		return bytes;
	}

	/** Returns whether the shapes are others than before. */
	async refresh(shapesVersion) {
		const isOther = shapesVersion !== this.about.shapes;
		if (isOther) {
			const [shapes, textures] = await Promise.all(shapesAddresses(shapesVersion).map(url => this.#load(url)));
			this.shapes = JSON.parse(new TextDecoder().decode(shapes));
			this.textures = textures.buffer;
			this.about.shapes = shapesVersion;
		}
		return isOther;
	}

	async refreshTops() {
		const { about } = this, tops = await loadTops(about);
		if (about === this.about) this.tops = tops;
	}

	/** Takes over the heights that are others now: the place of each in the file, and then its new number. */
	changeTops(changes) {
		for (let i = 0; i < changes.length; i += 2) this.tops[changes[i]] = changes[i + 1];
	}

	/** What changed on the server since this page last heard of it. */
	async missed() {
		const [about, list] = await Promise.all([json('map.json'), loadList(this.about)]);
		const files = [...filesIn(list)].filter(([level, x, z, , version]) =>
			this.#versions.get(`${level}/${x}_${z}`) !== version);
		return { shapes: about.shapes, files, version: list.version };
	}

	/** How high the roofs or the ground are at a block. */
	heightAt(x, z, plane) {
		const { size, west, north } = this.about;
		const spot = v => Math.min(size - 1, Math.max(0, v >> SPOT_BITS));
		return this.tops[(plane * size + spot(z - north)) * size + spot(x - west)] * 2 + BOTTOM;
	}
}

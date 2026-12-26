// What the server knows about the city: its place, the shapes of blocks, which files there are, and how high it is.
import { load, loadChange } from './file.js';
import { Heights } from './heights.js';
import { PROPS } from './levels.js';
import { readAddress } from './worlds.js';

const TRY_AGAIN = 2000;

const json = async url => (await ask(url)).json();

/** The first time, the answers index.html asked for early; from then on, new ones. Goes on asking until one comes. */
async function ask(url) {
	const first = early[url] ?? fetch(url).catch(() => null);
	delete early[url];
	let answer = await first;
	while (!answer || answer.status >= 500) {
		await new Promise(done => setTimeout(done, TRY_AGAIN));
		answer = await fetch(url).catch(() => null);
	}
	return answer;
}

/** Null when there is no such file. */
async function unzip(url) {
	const answer = await ask(url);
	return answer.ok && new Response(answer.body.pipeThrough(new DecompressionStream('gzip')));
}

// A world has no files yet when it has only just come onto the map
const loadList = async ({ folder }) => (await unzip(`data/${folder}list.gz`) || new Response('{}')).json();
const bytesOf = async answer => new Uint8Array(await answer.arrayBuffer());
const loadTops = async ({ folder, size }) => bytesOf(await unzip(`data/${folder}tops.gz`) || new Response(new Uint8Array(size * size * 2)));
const loadHeights = async world => Heights.of(world, await loadTops(world));

/** Only what the first picture needs. The rest has to follow. */
async function loadFirstHeights(world) {
	const files = await Promise.all(['rough', ...earlyTops.map(name => `tops/${name}`)].map(name => unzip(`data/${world.folder}${name}.gz`)));
	const [rough, ...tiles] = await Promise.all(files.map(file => file && bytesOf(file)));
	return rough ? new Heights(world, rough, earlyTops.map((name, i) => [name, tiles[i]]).filter(([, tile]) => tile)) : loadHeights(world);
}
const shapesAddresses = version => ['shapes.json.gz', 'textures.gz'].map(name =>
	new URL(`data/${name}?v=${version}`, location).href);
const loadShapes = version => Promise.all(shapesAddresses(version).map(loadSurely));

/** Without the shapes there are no real blocks, so it goes on asking for them. */
async function loadSurely(url) {
	for (;;) {
		try {
			return (await load(url)).bytes;
		} catch {
			await new Promise(done => setTimeout(done, TRY_AGAIN));
		}
	}
}

/** Every file of the list as [level, x, z, which of its four pieces there are, version]. */
function* filesIn(list) {
	for (const [level, numbers] of Object.entries(list)) {
		if (level === 'version') continue;
		for (let i = 0; i < numbers.length; i += 4) yield [+level, ...numbers.slice(i, i + 4)];
	}
}

/** Starts as soon as this file is here, while the rest of the page is still on its way. */
const start = loadAbout().then(async ({ worlds, ...about }) => {
	const { world } = readAddress(worlds), [list, heights] = await Promise.all([loadList(world), known ? loadFirstHeights(world) : loadHeights(world)]);
	return { worlds, about, world, list, heights };
});

/** While the server is starting there is no world on the map yet. */
async function loadAbout() {
	if (known?.about.worlds.length) return known.about;
	for (;;) {
		const about = await json('map.json');
		if (about.worlds.length) return about;
		await new Promise(resolve => setTimeout(resolve, 1000));
	}
}

export class City {
	/** Promises the shapes, which only the workers read, and the pictures of blocks. The first picture does without them. */
	shapes;
	#pieces;
	#versions;
	/** The address of each file when it was loaded first, by the same without a version. */
	#first = new Map();
	/** The highest version of any file that this page has heard of. */
	version;
	/** How high everything is in the open world. */
	heights;
	/** Kept once all heights are here, and not only those around the first picture. */
	isComplete;

	static async load() {
		const city = new City(), { world, list, heights, ...rest } = await start;
		Object.assign(city, rest);
		shapesAddresses(city.about.shapes).forEach(url => city.firstAddress(url));
		city.show({ world, list, heights });
		city.isComplete = known ? loadTops(world).then(all => heights.complete(all)) : Promise.resolve();
		return city;
	}

	/** Fetches what `show` needs to go over to another world. The shapes are the same for all, but may have grown. */
	async fetch(world) {
		const [{ shapes, props }, list, heights] = await Promise.all([json('map.json'), loadList(world), loadHeights(world)]);
		return { world, shapes, props, list, heights };
	}

	show({ world, list, heights }) {
		/** What the server says about the open world: where it lies, and what kind it is. */
		this.about = { ...this.about, ...world };
		this.heights = heights;
		this.#pieces = Array.from({ length: PROPS + 1 }, () => new Map());
		this.#versions = new Map();
		this.version = list.version ?? 0;
		for (const file of filesIn(list)) this.note(file);
	}

	note([level, x, z, pieces, version]) {
		this.#pieces[level].set(`${x}_${z}`, pieces);
		this.#versions.set(`${level}/${x}_${z}`, version);
	}

	/** Under which address a file was loaded first, when that is another one than now. Otherwise notes this one. */
	firstAddress(url) {
		const path = url.split('?')[0], first = this.#first.get(path);
		if (!first) this.#first.set(path, url);
		return first === url ? undefined : first;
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

	/** They are large, and the first picture does without them. Has to follow once that has all it needs. */
	loadShapes() {
		this.shapes = loadShapes(this.about.shapes);
	}

	/** Returns whether the shapes are others than before. */
	async refresh(shapesVersion) {
		const isOther = shapesVersion !== this.about.shapes;
		if (isOther) {
			const addresses = shapesAddresses(shapesVersion);
			// Copies, since the shapes are given away to a worker
			this.shapes = Promise.all(addresses.map(url => loadChange(url, this.firstAddress(url)).then(({ bytes }) => bytes.slice())));
			await this.shapes;
			this.about.shapes = shapesVersion;
		}
		return isOther;
	}

	async refreshHeights() {
		const { about } = this, heights = await loadHeights(about);
		if (about === this.about) this.heights = heights;
	}

	/** What the server says now, when index.html could have been an old one out of the browser's store. */
	async confirm() {
		return known ? json('map.json') : this.about;
	}

	/** What changed on the server since this page last heard of it. */
	async missed() {
		const [about, list] = await Promise.all([json('map.json'), loadList(this.about)]);
		const files = [...filesIn(list)].filter(([level, x, z, , version]) =>
			this.#versions.get(`${level}/${x}_${z}`) !== version);
		return { shapes: about.shapes, props: about.props, files, version: list.version };
	}
}

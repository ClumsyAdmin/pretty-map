// What the server knows about the city: its place, the shapes of blocks, which files there are, and how high it is.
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

async function unzip(url) {
	const answer = await ask(url);
	return new Response(answer.body.pipeThrough(new DecompressionStream('gzip')));
}

const loadList = async () => (await unzip('data/list.gz')).json();
const loadTops = async () => new Uint8Array(await (await unzip('data/tops.gz')).arrayBuffer());
/** The shapes stay packed: only the workers read them. */
const loadShapes = version => Promise.all([
	ask(`data/shapes.json.gz?v=${version}`).then(answer => answer.arrayBuffer()),
	unzip(`data/textures.gz?v=${version}`).then(answer => answer.arrayBuffer()),
]);

/** Every file of the list as [level, x, z, which of its four pieces there are, version]. */
function* filesIn(list) {
	for (const [level, numbers] of Object.entries(list)) {
		for (let i = 0; i < numbers.length; i += 4) yield [+level, ...numbers.slice(i, i + 4)];
	}
}

/** Starts as soon as this file is here, while the rest of the page is still on its way. */
const start = json('map.json').then(async about => {
	const [list, tops] = await Promise.all([loadList(), loadTops()]);
	// The shapes are large, and the first picture does without them
	return { about, shapes: loadShapes(about.shapes), list, tops };
});

export class City {
	/** Promises the packed shapes and the pictures of blocks. The first picture does without them. */
	shapes;
	#pieces = Array.from({ length: LEVELS }, () => new Map());
	#versions = new Map();

	static async load() {
		const city = new City(), { list, ...rest } = await start;
		Object.assign(city, rest);
		for (const file of filesIn(list)) city.note(file);
		return city;
	}

	note([level, x, z, pieces, version]) {
		this.#pieces[level].set(`${x}_${z}`, pieces);
		this.#versions.set(`${level}/${x}_${z}`, version);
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
		return new URL(`data/${level}/${x}_${z}.gz?v=${this.#versions.get(`${level}/${x}_${z}`)}`, location).href;
	}

	/** Returns whether the shapes are others than before. */
	async refresh(shapesVersion) {
		const isOther = shapesVersion !== this.about.shapes;
		if (isOther) {
			this.shapes = loadShapes(shapesVersion);
			await this.shapes;
			this.about.shapes = shapesVersion;
		}
		return isOther;
	}

	async refreshTops() {
		this.tops = await loadTops();
	}

	/** What changed on the server since this page last heard of it. */
	async missed() {
		const [about, list] = await Promise.all([json('map.json'), loadList()]);
		const files = [...filesIn(list)].filter(([level, x, z, , version]) =>
			this.#versions.get(`${level}/${x}_${z}`) !== version);
		return { shapes: about.shapes, files };
	}

	/** How high the roofs of a square reach, in blocks from the bottom of the world. Knows nothing of single masts. */
	highestIn(x, z, width) {
		const { size, west, north } = this.about, spot = v => Math.min(size - 1, Math.max(0, v >> SPOT_BITS));
		let highest = 0;
		for (let row = spot(z - north), last = spot(z - north + width - 1); row <= last; row++) {
			for (let i = spot(x - west), end = spot(x - west + width - 1); i <= end; i++) {
				highest = Math.max(highest, this.tops[row * size + i]);
			}
		}
		return highest * 2;
	}

	/** How high the roofs or the ground are at a block. */
	heightAt(x, z, plane) {
		const { size, west, north } = this.about;
		const spot = v => Math.min(size - 1, Math.max(0, v >> SPOT_BITS));
		return this.tops[(plane * size + spot(z - north)) * size + spot(x - west)] * 2 + BOTTOM;
	}
}

// How high the roofs and the ground are, one number for each 8 x 8 blocks. docs/map-format.md describes the files.

/** Heights are halved to fit into a byte, and counted from the bottom of the world. */
export const BOTTOM = -64;
export const ROOFS = 0, GROUND = 1;

/** Spots are 8 blocks wide, rough ones 8 spots, and the files in tops/ hold 64 x 64 spots. */
const SPOT_BITS = 3, ROUGH_BITS = 3, TILE_BITS = 6, TILE = 1 << TILE_BITS;

export class Heights {
	#size;
	#west;
	#north;
	/** The highest roof and the lowest ground of 8 x 8 spots each. */
	#rough;
	/** By their name: exact heights of some places, until all are here. */
	#tiles;
	#all = null;
	/** What changed while all heights were on their way. */
	#late = [];

	/** All that is known of a world. `tiles` are [name, bytes]. */
	constructor({ size, west, north }, rough, tiles) {
		this.#size = size;
		this.#west = west;
		this.#north = north;
		this.#rough = rough;
		this.#tiles = new Map(tiles);
	}

	/** Knows everything at once. */
	static of(world, all) {
		const heights = new Heights(world, null, []);
		heights.complete(all);
		return heights;
	}

	/** All heights are here. */
	complete(all) {
		this.#all = all;
		this.#tiles.clear();
		if (!this.#rough) {
			this.#rough = new Uint8Array(2 * (this.#size >> ROUGH_BITS) ** 2);
			for (let i = 0; i < this.#rough.length; i++) this.#refreshRough(i);
		}
		this.change(this.#late);
		this.#late = [];
	}

	#refreshRough(i) {
		const wide = this.#size >> ROUGH_BITS, plane = i < wide * wide ? ROOFS : GROUND, at = i - plane * wide * wide;
		const from = ((plane * this.#size + (at / wide | 0) * 8) * this.#size) + at % wide * 8;
		let value = this.#all[from];
		for (let z = 0; z < 8; z++) {
			for (let x = 0; x < 8; x++) {
				const height = this.#all[from + z * this.#size + x];
				if (plane === ROOFS ? height > value : height < value) value = height;
			}
		}
		this.#rough[i] = value;
	}

	/** Takes over what is different now: the place of each height in tops.gz, and then its new number. */
	change(changes) {
		if (!this.#all) return void (this.#late = this.#late.concat(changes));
		const rough = new Set(), size = this.#size;
		for (let i = 0; i < changes.length; i += 2) {
			const at = changes[i], row = at / size | 0, plane = row < size ? ROOFS : GROUND;
			this.#all[at] = changes[i + 1];
			rough.add((plane * (size >> ROUGH_BITS) + (row - plane * size >> ROUGH_BITS)) * (size >> ROUGH_BITS) + (at % size >> ROUGH_BITS));
		}
		for (const i of rough) this.#refreshRough(i);
	}

	/** How high the roofs of a square reach, in blocks from the bottom of the world. Knows nothing of single masts. */
	highestIn(x, z, width) {
		let highest = 0;
		this.#eachRough(x, z, width, ROOFS, height => {
			highest = Math.max(highest, height);
		});
		return highest * 2;
	}

	/** The same for the lowest ground. */
	lowestIn(x, z, width) {
		let lowest = 255;
		this.#eachRough(x, z, width, GROUND, height => {
			lowest = Math.min(lowest, height);
		});
		return lowest * 2;
	}

	/** Squares are as wide as pieces, and so never smaller than a rough spot. */
	#eachRough(x, z, width, plane, look) {
		const wide = this.#size >> ROUGH_BITS, bits = SPOT_BITS + ROUGH_BITS;
		const spot = v => Math.min(wide - 1, Math.max(0, v >> bits));
		const [west, east] = [x - this.#west, x - this.#west + width - 1].map(spot);
		const [north, south] = [z - this.#north, z - this.#north + width - 1].map(spot);
		for (let row = north; row <= south; row++) {
			for (let column = west; column <= east; column++) look(this.#rough[(plane * wide + row) * wide + column]);
		}
	}

	/** How high the roofs or the ground are at a block. */
	at(x, z, plane) {
		const size = this.#size, spot = v => Math.min(size - 1, Math.max(0, v >> SPOT_BITS));
		const column = spot(x - this.#west), row = spot(z - this.#north);
		if (this.#all) return this.#all[(plane * size + row) * size + column] * 2 + BOTTOM;
		const spotX = column + (this.#west >> SPOT_BITS), spotZ = row + (this.#north >> SPOT_BITS);
		const tile = this.#tiles.get(`${spotX >> TILE_BITS}_${spotZ >> TILE_BITS}`), wide = size >> ROUGH_BITS;
		return BOTTOM + 2 * (tile ? tile[(plane * TILE + (spotZ & TILE - 1)) * TILE + (spotX & TILE - 1)]
			: this.#rough[(plane * wide + (row >> ROUGH_BITS)) * wide + (column >> ROUGH_BITS)]);
	}
}

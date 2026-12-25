// Fetches the pieces of the city that the picture needs, and keeps them on the graphics chip.
import { discard, upload } from './graphics.js';
import { touch } from './redraw.js';
import { workers } from './workers.js';

/** Levels up to this one are made of cells, coarser ones of columns. */
export const LAST_CELLS = 2;
/** The coarsest level. */
export const COARSEST = 6;
/** Real blocks. Their files are those of level 0, where cells would be as large as blocks. */
export const BLOCKS = -1;

const FILES_AT_ONCE = 20;
/** Finished pieces go to the graphics chip a few per frame, so that no frame has to wait for a crowd of them. */
const BYTES_PER_FRAME = 1.5e6, MS_PER_FRAME = 3;
/** Keep this many pieces; beyond that, those that were not in the picture for so many frames go. */
const KEPT = 700, FORGET_AFTER = 200;
const TRY_AGAIN = 5000;

/** How many blocks wide a piece is. */
export const widthOf = level => 64 * 2 ** Math.max(level, 0);
const fileLevel = level => Math.max(0, level);
const kindOf = level => level === BLOCKS ? 'near' : level <= LAST_CELLS ? 'cells' : 'far';

export class Pieces {
	#gl;
	#city;
	#pieces = new Map();
	#wanted = new Map();
	#finished = [];
	#files = 0;
	/** Files that are being fetched because something in them is new. */
	#renewing = new Set();
	#measured = { bytes: 0, files: 0, fetchMs: 0, unpackMs: 0, meshMs: 0, meshes: 0 };
	/** Pieces that are on their way. */
	coming = 0;
	/** The number of the frame that is being drawn. */
	frame = 0;

	constructor(gl, city) {
		this.#gl = gl;
		this.#city = city;
		for (const worker of workers) this.#hire(worker);
	}

	#hire(worker) {
		worker.files = 0;
		worker.postMessage({ shapes: this.#city.shapes });
		worker.onmessage = ({ data }) => {
			if (!data.done) {
				this.#finished.push(data);
				return;
			}
			worker.files--;
			this.#files--;
			this.#measured.files++;
			this.#measured.bytes += data.size;
			this.#measured.fetchMs += data.times[0];
			this.#measured.unpackMs += data.times[1];
			this.#renewing.delete(data.url.split('?')[0]);
			touch();
		};
	}

	/** With the world, so that what is still on its way when another one opens cannot end up in there. */
	#nameOf(level, x, z) {
		return `${this.#city.about.id}:${level}/${x}_${z}`;
	}

	/** Lets go of everything, for another world. */
	clear() {
		for (const piece of this.#pieces.values()) this.#drop(piece);
		this.#pieces.clear();
		this.#wanted.clear();
	}

	get count() {
		return this.#pieces.size;
	}

	get isAsking() {
		return this.#wanted.size > 0;
	}

	has(level, x, z) {
		return this.#city.has(fileLevel(level), x, z);
	}

	/** Returns a piece, and notes that it is wanted when it is not here yet. Null when there is nothing at that place. */
	get(level, x, z, distance) {
		const id = this.#nameOf(level, x, z);
		let piece = this.#pieces.get(id);
		if (!piece) {
			if (!this.has(level, x, z)) return null;
			piece = this.#add(level, x, z);
		}
		piece.used = this.frame;
		if (piece.state === 'wanted') this.#wanted.set(piece, distance);
		return piece;
	}

	#add(level, x, z) {
		const piece = { id: this.#nameOf(level, x, z), level, x, z, state: 'wanted', used: this.frame };
		this.#pieces.set(piece.id, piece);
		return piece;
	}

	/** Sends for what is wanted: first the rough city, then what is near. */
	ask() {
		const worth = (piece, distance) => distance
			+ (piece.level > LAST_CELLS ? -1e6 : piece.level === BLOCKS ? 60 : 0);
		const sorted = [...this.#wanted].sort((a, b) => worth(...a) - worth(...b));
		for (const [{ level, x, z, state }] of sorted) {
			if (this.#files >= FILES_AT_ONCE) break;
			if (state === 'wanted') this.#askFile(level, x >> 1, z >> 1);
		}
		this.#wanted.clear();
	}

	/** Four neighbours always come in one file. */
	#askFile(level, fileX, fileZ) {
		const ids = [0, 1, 2, 3].map(i => {
			const x = fileX * 2 + (i & 1), z = fileZ * 2 + (i >> 1);
			if (!this.has(level, x, z)) return null;
			const piece = this.#pieces.get(this.#nameOf(level, x, z)) ?? this.#add(level, x, z);
			if (piece.state !== 'wanted') return null;
			piece.state = 'coming';
			return piece.id;
		});
		this.#send(level, fileX, fileZ, ids);
	}

	#send(level, fileX, fileZ, ids) {
		const url = this.#city.address(fileLevel(level), fileX, fileZ), base = this.#city.firstAddress(url);
		// One that changes again and again always goes to the same worker, which remembers it
		const worker = base ? workers[(fileX + fileZ & 0xffff) % workers.length] : workers.reduce((a, b) => a.files <= b.files ? a : b);
		worker.files++;
		this.#files++;
		this.coming += ids.filter(Boolean).length;
		worker.postMessage({ ids, kind: kindOf(level), url, base });
	}

	/** Hands finished pieces to the graphics chip. */
	unpack() {
		const from = performance.now();
		let left = BYTES_PER_FRAME;
		while (this.#finished.length && left > 0 && performance.now() - from < MS_PER_FRAME) {
			const mesh = this.#finished.shift();
			left -= (mesh.solid?.byteLength ?? 0) + (mesh.clear?.byteLength ?? 0);
			this.#take(mesh);
		}
	}

	#take(mesh) {
		this.coming--;
		const piece = this.#pieces.get(mesh.id);
		if (!piece) return;
		if (mesh.error) {
			if (piece.state === 'here') setTimeout(() => this.#spoil(piece), TRY_AGAIN);
			else piece.state = 'none';
			return;
		}
		this.#measured.meshMs += mesh.ms;
		this.#measured.meshes++;
		this.#drop(piece);
		piece.solid = upload(this.#gl, mesh.solid);
		piece.clear = upload(this.#gl, mesh.clear);
		piece.parts = mesh.parts;
		piece.lowest = mesh.lo;
		piece.height = mesh.h;
		piece.state = 'here';
		touch();
	}

	#drop(piece) {
		discard(this.#gl, piece.solid);
		discard(this.#gl, piece.clear);
	}

	/** Lets go of what was not seen for a while. */
	tidy() {
		if (this.#pieces.size <= KEPT) return;
		for (const piece of this.#pieces.values()) {
			if (piece.state === 'here' && piece.used < this.frame - FORGET_AFTER) {
				this.#drop(piece);
				this.#pieces.delete(piece.id);
			}
		}
	}

	showShapes() {
		for (const worker of workers) worker.postMessage({ shapes: this.#city.shapes });
	}

	#spoil(piece) {
		piece.isOld = true;
		touch();
	}

	/** Somebody built something. What is in the picture is fetched by `refresh`, and all else when it gets there. */
	renew(files) {
		for (const file of files) {
			this.#city.note(file);
			const [fileLevel, fileX, fileZ] = file, level = fileLevel || BLOCKS;
			for (const piece of this.#inFile(level, fileX, fileZ)) {
				if (piece && !this.has(level, piece.x, piece.z)) {
					this.#drop(piece);
					this.#pieces.delete(piece.id);
				} else if (piece && piece.state !== 'wanted') {
					// One that was empty may have something now
					if (piece.state === 'none') piece.state = 'wanted';
					else this.#spoil(piece);
				}
			}
		}
	}

	#inFile(level, fileX, fileZ) {
		return [0, 1, 2, 3].map(i => this.#pieces.get(this.#nameOf(level, fileX * 2 + (i & 1), fileZ * 2 + (i >> 1))));
	}

	/** Fetches what is new in the pieces that are drawn. The old ones stay until the new ones are here. */
	refresh(items) {
		for (const { piece: { isOld, state, level, x, z } } of items) {
			if (!isOld || state !== 'here') continue;
			const fileX = x >> 1, fileZ = z >> 1, path = this.#city.address(fileLevel(level), fileX, fileZ).split('?')[0];
			// Otherwise an older answer could come last
			if (this.#renewing.has(path)) continue;
			this.#renewing.add(path);
			this.#send(level, fileX, fileZ, this.#inFile(level, fileX, fileZ).map(piece => {
				if (!piece?.isOld || piece.state !== 'here') return null;
				piece.isOld = false;
				return piece.id;
			}));
		}
	}

	get measured() {
		const { bytes, files, fetchMs, unpackMs, meshMs, meshes } = this.#measured;
		return { bytes, files, fetchMs: Math.round(fetchMs / files), unpackMs: Math.round(unpackMs / files),
			buildMs: Math.round(meshMs / meshes), pieces: meshes, coming: this.coming, open: this.#files };
	}
}

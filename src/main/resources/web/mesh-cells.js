// The city from some way off: cells of 2 or 4 blocks. On top they wear a picture with one colour for each block (or for
// 2 x 2 blocks), and everywhere else each has one colour. Equal faces side by side become one.
import { free } from './free.js';
import { HIDDEN, readCells, readSkin, SIZE, WIDE } from './piece.js';
import { FaceList, isEvenAlong, isEvenUp, isOnEdge, join, LONGEST, ShadeBox, SIDE_X, SIDE_Y, SIDE_Z, Skyline, UP } from './mesh-parts.js';

const X = 0, Y = 1, Z = 2;
/** For each side: along which way the face runs, which way is up on it, and whether it runs backwards. */
const LIES = [[Z, Y, 1], [Z, Y, -1], [X, Z, 1], [X, Z, 1], [X, Y, -1], [X, Y, 1]];
const IS_CELL = new Uint8Array(65536).fill(1, 1);
const OPEN_CORNERS = 255, FULL_LIGHT = 6;
/** Instead of the light of the sky: the face is lit like a top. shaders.js knows this number too. */
const LIKE_TOP = 7;
/** Instead of a colour: the face wears the picture. Colours have 15 bits. */
const WEARS_SKIN = 1 << 15;

/** The colours of deep and of shallow water as CoarseCells makes them, and how far others may be from those between them. */
const DEEP = [5.5, 13.7, 14.8], SHALLOW = [15.5, 22.4, 22.9], NEARLY = 2.5;
/** How many cells a wall below water goes down, and its colours from deep to shallow water: about those of the ground. */
const BANK = 10, BANK_COLOURS = [[13, 13, 12], [15, 15, 13], [19, 18, 15], [23, 21, 17], [26, 24, 19]].map(([r, g, b]) => r << 10 | g << 5 | b);

/** `isWorn` says that it wears a picture which is not in the piece itself. */
export function meshCells(bytes, isWorn) {
	const piece = readCells(bytes), { lowest, height } = piece;
	const skyline = new Skyline(piece, IS_CELL), shade = new ShadeBox(piece, IS_CELL);
	const visible = findVisible(piece), skin = readSkin(bytes, piece.end);
	const lists = [];
	for (let side = 0; side < 6; side++) lists.push(joinFaces(side, findFaces(side, piece, visible, skyline, shade, !!skin || isWorn), piece));
	addBanks(lists, visible, lowest);
	free(piece.cells, piece.filled, shade.full);
	const { faces, parts } = join(lists);
	return { solid: faces, clear: new Uint32Array(0), parts, lo: lowest, h: height, skin };
}

/** Returns the runs of cells that are not hidden, without the margin, which is only looked at. */
function findVisible({ height, filled }) {
	const runs = [];
	for (let i = 0; i < filled.length; i += 3) {
		const column = filled[i] / height | 0, x = column % WIDE, z = column / WIDE | 0;
		if (filled[i + 2] === HIDDEN || x < 1 || x > SIZE || z < 1 || z > SIZE) continue;
		runs.push({ x, z, colour: filled[i + 2], from: filled[i] - column * height, to: filled[i + 1] - column * height });
	}
	return runs;
}

/** Returns the open faces of one side, slice by slice: where each lies in its slice, and its colour, corners and light. */
function findFaces(side, { height }, visible, skyline, shade, hasSkin) {
	const [u, v, way] = LIES[side], across = side >> 1, size = [SIZE, height, SIZE], wide = size[u];
	const slices = Array.from({ length: size[across] }, () => null);
	const front = shade.steps[across] * (side & 1 ? 1 : -1);
	const along = shade.steps[u] * way, up = shade.steps[v] * (side === UP ? -1 : 1);
	const at = [0, 0, 0];

	for (const { x, z, colour, from, to } of visible) {
		at[X] = x - 1;
		at[Z] = z - 1;
		const onEdge = isOnEdge(side, x, z), bottom = shade.at(x, 0, z) + front;
		// Only the highest cell of a column: what lies below a bridge is not in the picture. 1 more, as with colours
		const worn = side === UP && hasSkin ? skyline.top(x, z) : -1;
		for (let y = from; y < to; y++) {
			const before = bottom + y;
			let look;
			if (shade.full[before] && y + SIDE_Y[side] < height) {
				// Where two versions meet, the edge goes down a little, so that no gap shows, also below bridges
				const above = before - front + 1;
				if (!onEdge || shade.full[above] && shade.full[above + 1]) continue;
				// Rough water stands a little higher than fine water, and the side of that step would be a dark line
				look = (colour | OPEN_CORNERS << 16 | (shallowness(colour - 1) < 0 ? FULL_LIGHT : LIKE_TOP) << 24) >>> 0;
			} else {
				const light = skyline.light(x + SIDE_X[side], y + SIDE_Y[side], z + SIDE_Z[side], 1);
				look = ((y === worn ? WEARS_SKIN + 1 : colour) | shade.corners(before, along, up) << 16 | light << 24) >>> 0;
			}
			at[Y] = y;
			(slices[at[across]] ??= new FaceList(64)).add(at[v] * wide + at[u], look);
		}
	}
	return slices;
}

/**
 * Below the top of water everything is hidden. Finer pieces have clear water, and through that the sky would show at the
 * edge of this one. So a plain wall closes it there.
 */
function addBanks(lists, visible, lowest) {
	/** For each column of water its lowest cell with something to see, and which colour goes below that. Otherwise -1. */
	const bottoms = new Int16Array(WIDE * WIDE).fill(-1), kinds = BANK_COLOURS.length;
	for (let i = visible.length - 1; i >= 0; i--) {
		const { x, z, colour, from } = visible[i], shallow = shallowness(colour - 1);
		bottoms[z * WIDE + x] = shallow < 0 ? -1 : from * kinds + Math.round(shallow * (kinds - 1));
	}
	for (const [side, edge] of [[0, 1], [1, SIZE], [4, 1], [5, SIZE]]) {
		const bottomAt = i => side < 2 ? bottoms[i * WIDE + edge] : bottoms[edge * WIDE + i];
		for (let i = 1; i <= SIZE;) {
			const bottom = bottomAt(i), start = i;
			while (++i <= SIZE && i - start < LONGEST && bottomAt(i) === bottom);
			const y = lowest + (bottom / kinds | 0), high = Math.min(BANK, y);
			if (bottom < 0 || high < 1) continue;
			const x = side < 2 ? edge - 1 : start - 1, z = side < 2 ? start - 1 : edge - 1;
			lists[side].add((x | z << 6 | y - high << 12 | side << 21 | OPEN_CORNERS << 24) >>> 0,
				(BANK_COLOURS[bottom % kinds] | i - start - 1 << 16 | high - 1 << 21 | LIKE_TOP << 26) >>> 0);
		}
	}
}

/** Tells deep water (0) from shallow water (1) by its colour of 15 bits. Below 0 it is no water. */
function shallowness(colour) {
	const own = [(colour >> 10) - DEEP[0], (colour >> 5 & 31) - DEEP[1], (colour & 31) - DEEP[2]];
	const way = SHALLOW.map((to, i) => to - DEEP[i]), dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	const share = Math.min(1, Math.max(0, dot(own, way) / dot(way, way)));
	return Math.hypot(...own.map((c, i) => c - way[i] * share)) < NEARLY ? share : -1;
}

/** Covers each slice with as few rectangles as a simple search finds: first as wide as possible, then as high. */
function joinFaces(side, slices, { height, lowest }) {
	const [u, v] = LIES[side], across = side >> 1, size = [SIZE, height, SIZE], wide = size[u], high = size[v];
	const mask = new Uint32Array(wide * high), list = new FaceList(), at = [0, 0, 0];
	// Between which places each row of the mask has faces: most of it is empty
	const firsts = new Uint8Array(high), lasts = new Int8Array(high);
	slices.forEach((slice, depth) => {
		if (!slice) return;
		const { numbers, length } = slice;
		at[across] = depth;
		firsts.fill(SIZE);
		lasts.fill(-1);
		for (let n = 0; n < length; n += 2) {
			const place = numbers[n], j = place / wide | 0, i = place - j * wide;
			mask[place] = numbers[n + 1];
			if (i < firsts[j]) firsts[j] = i;
			if (i > lasts[j]) lasts[j] = i;
		}
		for (let j = 0; j < high; j++) {
			for (let i = firsts[j]; i <= lasts[j]; i++) {
				const k = j * wide + i, look = mask[k];
				if (!look) continue;
				const corners = look >>> 16 & 255;
				let w = 1, h = 1;
				if (isEvenAlong(corners)) while (w < LONGEST && i + w < wide && mask[k + w] === look) w++;
				if (isEvenUp(corners)) while (h < LONGEST && j + h < high && isRow(mask, k + h * wide, w, look)) h++;
				for (let row = 0; row < h; row++) for (let c = k + row * wide, end = c + w; c < end; c++) mask[c] = 0;
				at[u] = i;
				at[v] = j;
				list.add((at[X] | at[Z] << 6 | at[Y] + lowest << 12 | side << 21 | (look >>> 16 & 255) << 24) >>> 0,
					(look & 65535) - 1 | w - 1 << 16 | h - 1 << 21 | look >>> 24 << 26);
			}
		}
		free(numbers);
	});
	free(mask);
	return list;
}

function isRow(mask, from, length, look) {
	for (let i = from; i < from + length; i++) if (mask[i] !== look) return false;
	return true;
}

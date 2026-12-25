// The city from some way off: cells of 2 or 4 blocks, each in one colour. Equal faces side by side become one.
import { COLUMNS, HIDDEN, readCells, SIZE, WIDE } from './piece.js';
import { FaceList, isEven, isOnEdge, join, LONGEST, ShadeBox, SIDE_X, SIDE_Y, SIDE_Z, Skyline, UP } from './mesh-parts.js';

const X = 0, Y = 1, Z = 2;
/** For each side: along which way the face runs, which way is up on it, and whether it runs backwards. */
const LIES = [[Z, Y, 1], [Z, Y, -1], [X, Z, 1], [X, Z, 1], [X, Y, -1], [X, Y, 1]];
const IS_CELL = new Uint8Array(65536).fill(1, 1);
const OPEN_CORNERS = 255, FULL_LIGHT = 6;

export function meshCells(bytes) {
	const { lowest, height, cells } = readCells(bytes);
	const skyline = new Skyline(cells, height, IS_CELL);
	const shade = new ShadeBox(cells, height, IS_CELL);
	const lists = [];
	for (let side = 0; side < 6; side++) lists.push(meshSide(side, cells, height, lowest, skyline, shade));
	const { faces, parts } = join(lists);
	return { solid: faces, clear: new Uint32Array(0), parts, lo: lowest, h: height };
}

/** Goes through the piece slice by slice, and draws each slice as a mask of colours, corners and light. */
function meshSide(side, cells, height, lowest, skyline, shade) {
	const [u, v, way] = LIES[side], across = side >> 1;
	const size = [SIZE, height, SIZE], step = [height, 1, WIDE * height];
	const wide = size[u], high = size[v], mask = new Uint32Array(wide * high);
	const front = shade.steps[across] * (side & 1 ? 1 : -1);
	const along = shade.steps[u] * way, up = shade.steps[v] * (side === UP ? -1 : 1);
	const first = WIDE * height + height; // the cell at 1, 0, 1: the margin is only looked at
	const list = new FaceList(), at = [0, 0, 0];

	for (let slice = 0; slice < size[across]; slice++) {
		let isEmpty = true;
		at[across] = slice;
		for (let j = 0, k = 0; j < high; j++) {
			at[v] = j;
			let cell = first + slice * step[across] + j * step[v];
			for (let i = 0; i < wide; i++, k++, cell += step[u]) {
				mask[k] = 0;
				const colour = cells[cell];
				if (!colour || colour === HIDDEN) continue;
				at[u] = i;
				const x = at[X] + 1, y = at[Y], z = at[Z] + 1;
				const before = shade.at(x, y, z) + front;
				if (shade.full[before] && y + SIDE_Y[side] < height) {
					// Where two versions meet, the edge goes down a little, so that no gap shows
					if (!isOnEdge(side, x, z) || skyline.tops[z * WIDE + x] - y >= 2) continue;
					mask[k] = (colour | OPEN_CORNERS << 16 | FULL_LIGHT << 24) >>> 0;
				} else {
					const light = skyline.light(x + SIDE_X[side], y + SIDE_Y[side], z + SIDE_Z[side], 1);
					mask[k] = (colour | shade.corners(before, along, up) << 16 | light << 24) >>> 0;
				}
				isEmpty = false;
			}
		}
		if (!isEmpty) joinFaces(mask, wide, high, (i, j, w, h, look) => {
			at[u] = i;
			at[v] = j;
			list.add((at[X] | at[Z] << 6 | at[Y] + lowest << 12 | side << 21 | (look >>> 16 & 255) << 24) >>> 0,
				(look & 65535) - 1 | w - 1 << 16 | h - 1 << 21 | look >>> 24 << 26);
		});
	}
	return list;
}

/** Covers the mask with as few rectangles as a simple search finds: first as wide as possible, then as high. */
function joinFaces(mask, wide, high, add) {
	for (let j = 0, k = 0; j < high; j++) {
		for (let i = 0; i < wide; i++, k++) {
			const look = mask[k];
			if (!look) continue;
			let w = 1, h = 1;
			if (isEven(look >>> 16 & 255)) {
				while (w < LONGEST && i + w < wide && mask[k + w] === look) w++;
				while (h < LONGEST && j + h < high && isRow(mask, k + h * wide, w, look)) h++;
			}
			for (let row = 0; row < h; row++) mask.fill(0, k + row * wide, k + row * wide + w);
			add(i, j, w, h, look);
		}
	}
}

function isRow(mask, from, length, look) {
	for (let i = from; i < from + length; i++) if (mask[i] !== look) return false;
	return true;
}

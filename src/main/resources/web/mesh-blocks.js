// The city from close by: every face of every block that can be seen, with its light. Equal faces side by side become one.
import { HIDDEN, readCells, ROOM, SIZE, WIDE } from './piece.js';
import { CLEAR, COVERS, FLUSH, SIDE, SLANTED } from './block-shapes.js';
import { DOWN, FaceList, isEven, join, LONGEST, ShadeBox, SIDE_X, SIDE_Y, SIDE_Z, Skyline, UP } from './mesh-parts.js';

// What a face looks like, in one number: corners (8 bits), light (3), depth of water (3), clear, seen from outside
const NO_SHADE = 255, LIGHT = 8, DEPTH = 11, IS_CLEAR = 14, OUTSIDE = 15;
const DEEPEST = 7, BLOCKS_PER_DEPTH = 3;
/** Which way a face points, with one more for slanted ones. */
const FACINGS = SLANTED + 1;

export function meshBlocks(bytes, shapes) {
	const piece = readCells(bytes);
	const { cells, height } = piece;
	const skyline = new Skyline(cells, height, shapes.throwsShade);
	const shade = new ShadeBox(cells, height, shapes.isOpaque);
	const clear = new FaceList();
	// First what lies outside, then its small parts, then the rooms, each by the way it faces: the page skips what
	// cannot be seen
	const solid = Array.from({ length: 3 * FACINGS }, () => new FaceList());
	const marks = new Uint16Array(cells.length);
	for (const [quad, faces] of findFaces(piece, shapes, skyline, shade)) {
		const facing = shapes.facing[quad], isSmall = shapes.isSmall[quad];
		joinFaces(faces, quad, shapes, height, marks, (cell, look, w, h) => {
			const list = look >> IS_CLEAR & 1 ? clear : solid[(look >> OUTSIDE ? isSmall : 2) * FACINGS + facing];
			list.add(...pack(cell, look, w, h, quad, piece, shapes));
		});
	}
	const { faces, parts } = join(solid);
	return { solid: faces, clear: clear.used().slice(), parts, lo: piece.lowest, h: height };
}

/** Returns the faces that can be seen by their quad: the number of the cell, and the look. */
function findFaces({ cells, height }, shapes, skyline, shade) {
	const { firstFace, faceQuads, facePlaces, isOpaque, isFluid, joinsItself } = shapes;
	const step = [-height, height, -1, 1, -WIDE * height, WIDE * height];
	const byQuad = new Map();

	const at = (x, y, z) => y < 0 ? HIDDEN : y >= height ? 0 : cells[(z * WIDE + x) * height + y];
	const isOutside = (x, y, z) => {
		const block = at(x, y, z);
		if (!block) return 1;
		if (block >= ROOM || isOpaque[block]) return 0;
		for (let side = 0; side < 6; side++) {
			const nextX = x + SIDE_X[side], nextZ = z + SIDE_Z[side];
			if (nextX >= 0 && nextZ >= 0 && nextX < WIDE && nextZ < WIDE && !at(nextX, y + SIDE_Y[side], nextZ)) return 1;
		}
		return 0;
	};
	const waterDepth = cell => {
		const y = cell % height;
		if (y < height - 1 && isFluid[cells[cell + 1]]) return 0;
		let deep = 1;
		while (deep < (DEEPEST + 1) * BLOCKS_PER_DEPTH && y - deep >= 0 && !isOpaque[cells[cell - deep]]) deep++;
		return Math.min(DEEPEST, deep / BLOCKS_PER_DEPTH | 0);
	};

	for (let z = 1; z <= SIZE; z++) {
		for (let x = 1; x <= SIZE; x++) {
			const column = (z * WIDE + x) * height;
			for (let y = 0; y < height; y++) {
				const cell = column + y, block = cells[cell];
				if (!block || block >= ROOM) continue;
				const lastFace = firstFace[block + 1];
				if (firstFace[block] === lastFace) continue;
				const isWet = isFluid[block], depth = isWet ? waterDepth(cell) : 0;
				let ownOutside = -1;
				for (let i = firstFace[block]; i < lastFace; i++) {
					const quad = faceQuads[i], lies = facePlaces[i], side = lies & SIDE, isFlush = lies & FLUSH;
					const next = side === DOWN && y === 0 ? HIDDEN : side === UP && y === height - 1 ? 0 : cells[cell + step[side]];
					if (isFlush && (isOpaque[next] || joinsItself[block] && next === block || isWet && isFluid[next])) continue;
					if (isWet && side === UP && isFluid[next]) continue;
					if (isFlush && next && next < ROOM && shapes.hides(quad, side, next)) continue;

					// A face on the edge of its block gets the light of the next block
					const lightX = isFlush ? x + SIDE_X[side] : x;
					const lightY = isFlush ? y + SIDE_Y[side] : y;
					const lightZ = isFlush ? z + SIDE_Z[side] : z;
					let outside;
					if (isFlush) {
						outside = isOutside(lightX, lightY, lightZ);
					} else {
						if (ownOutside < 0) ownOutside = isOutside(x, y, z);
						outside = ownOutside;
					}
					const corners = !(lies & COVERS) ? NO_SHADE : shade.corners(shade.at(lightX, lightY, lightZ),
						shade.steps[shapes.alongAxis[quad]] * shapes.alongWay[quad],
						shade.steps[shapes.upAxis[quad]] * shapes.upWay[quad]);
					let list = byQuad.get(quad);
					if (!list) byQuad.set(quad, list = new FaceList(256));
					list.add(cell, corners | skyline.light(lightX, lightY, lightZ, 2) << LIGHT | depth << DEPTH
						| (lies & CLEAR ? 1 : 0) << IS_CLEAR | outside << OUTSIDE);
				}
			}
		}
	}
	return byQuad;
}

/** Joins faces of one quad that lie side by side and look the same. `marks` is empty before and after. */
function joinFaces({ numbers, length }, quad, shapes, height, marks, add) {
	const joins = shapes.joins[quad], step = [height, 1, WIDE * height];
	const along = step[shapes.alongAxis[quad]], up = step[shapes.upAxis[quad]];
	if (!joins) {
		for (let k = 0; k < length; k += 2) add(numbers[k], numbers[k + 1], 1, 1);
		return;
	}
	for (let k = 0; k < length; k += 2) marks[numbers[k]] = numbers[k + 1] + 1;
	for (let k = 0; k < length; k += 2) {
		const cell = numbers[k], look = numbers[k + 1], mark = look + 1;
		if (!marks[cell]) continue;
		let w = 1, h = 1;
		if (isEven(look & 255)) {
			if (joins & 1) while (w < LONGEST && marks[cell + w * along] === mark) w++;
			if (joins & 2) while (h < LONGEST && isRow(marks, cell + h * up, along, w, mark)) h++;
		}
		for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) marks[cell + j * up + i * along] = 0;
		add(cell, look, w, h);
	}
}

function isRow(marks, from, step, length, mark) {
	for (let i = 0; i < length; i++) if (marks[from + i * step] !== mark) return false;
	return true;
}

function pack(cell, look, w, h, quad, { height, lowest }, shapes) {
	const column = cell / height | 0;
	const at = [column % WIDE, cell - column * height, column / WIDE | 0];
	// An edge that runs backwards starts at the far end
	if (shapes.alongWay[quad] < 0) at[shapes.alongAxis[quad]] += w - 1;
	if (shapes.upWay[quad] < 0) at[shapes.upAxis[quad]] += h - 1;
	return [(at[0] - 1 | at[2] - 1 << 6 | at[1] + lowest << 12 | (look & 255) << 21) >>> 0,
		(quad | w - 1 << 16 | h - 1 << 21 | (look >> LIGHT & 7) << 26 | (look >> DEPTH & 7) << 29) >>> 0];
}

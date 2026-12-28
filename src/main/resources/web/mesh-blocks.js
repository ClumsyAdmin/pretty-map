// The city from close by: every face of every block that can be seen, with its light. Equal faces side by side become one.
import { AIR, HIDDEN, readCells, ROOM, SIZE, WIDE } from './piece.js';
import { free } from './free.js';
import { CLEAR, COVERS, FLUSH, SIDE, SLANTED } from './block-shapes.js';
import { DOWN, FaceList, isEvenAlong, isEvenUp, join, LONGEST, ShadeBox, SIDE_X, SIDE_Y, SIDE_Z, Skyline, UP } from './mesh-parts.js';

// What a face looks like, in one number: corners (8 bits), light (3), depth of water (3), clear, seen from outside
const NO_SHADE = 255, LIGHT = 8, DEPTH = 11, IS_CLEAR = 14, OUTSIDE = 15;
const DEEPEST = 7, BLOCKS_PER_DEPTH = 3;
/** Which way a face points, with one more for slanted ones. */
const FACINGS = SLANTED + 1;

export function meshBlocks(bytes, shapes) {
	const piece = readCells(bytes), { cells, height } = piece;
	const skyline = new Skyline(piece, shapes.throwsShade);
	const shade = new ShadeBox(piece, shapes.isOpaque);
	const clear = new FaceList();
	// First what lies outside, then its small parts, then the rooms, each by the way it faces: the page skips what
	// cannot be seen
	const solid = Array.from({ length: 3 * FACINGS }, () => new FaceList(256));
	const listFor = (quad, look) => {
		if (look >> IS_CLEAR & 1) return clear;
		return solid[(look >> OUTSIDE ? shapes.isSmall[quad] : 2) * FACINGS + shapes.facing[quad]];
	};
	const found = findFaces(piece, shapes, skyline, shade), { places, groups } = sortByQuad(found, shapes);
	free(found.quads, found.places, shade.full);
	const marks = new Uint16Array(cells.length);
	for (const { quad, from, to } of groups) {
		const add = packer(quad, piece, shapes, listFor);
		if (shapes.joins[quad]) {
			joinFaces(places, from, to, quad, shapes, height, marks, add);
		} else {
			for (let k = from; k < to; k += 2) add(places[k], places[k + 1], 1, 1);
		}
	}
	free(marks, places, cells, piece.filled);
	const { faces, parts } = join(solid);
	return { solid: faces, clear: fromBelow(clear, shapes), parts, lo: piece.lowest, h: height };
}

/**
 * What is clear lets through only what was painted before it. The eye is above, so the lowest comes first: the water below
 * ice before the ice. At the same height tops come last.
 */
function fromBelow(clear, { facing }) {
	const faces = clear.used(), sorted = new Uint32Array(faces.length), ends = new Uint32Array(1025);
	const stepOf = i => (faces[i] >>> 12 & 511) * 2 + (facing[faces[i + 1] & 65535] === UP ? 1 : 0);
	for (let i = 0; i < faces.length; i += 2) ends[stepOf(i) + 1] += 2;
	for (let i = 1; i < ends.length; i++) ends[i] += ends[i - 1];
	for (let i = 0; i < faces.length; i += 2) {
		const step = stepOf(i), to = ends[step];
		sorted[to] = faces[i];
		sorted[to + 1] = faces[i + 1];
		ends[step] = to + 2;
	}
	free(clear.numbers);
	return sorted;
}

/** Returns the faces that can be seen: the quad of each, and in another list the number of the cell and the look. */
function findFaces({ cells, height, filled }, shapes, skyline, shade) {
	const { firstFace, faceQuads, facePlaces, isOpaque, isFluid, joinsItself } = shapes;
	const { alongAxis, alongWay, upAxis, upWay } = shapes, shadeStep = shade.steps;
	const step = [-height, height, -1, 1, -WIDE * height, WIDE * height];
	const quads = new FaceList(1 << 14), places = new FaceList(1 << 15);

	const at = (x, y, z) => y < 0 ? HIDDEN : y >= height ? AIR : cells[(z * WIDE + x) * height + y];
	const isOutside = (x, y, z) => {
		const block = at(x, y, z);
		// Whoever looks at water sees what lies under it. Without a floor the sky would shine through
		if (!block || isFluid[block]) return 1;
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

	/** Whether nothing is seen of a block that has only its own kind around it, as deep in the sea or in a wall of glass. */
	const hidesItself = block => {
		for (let i = firstFace[block]; i < firstFace[block + 1]; i++) {
			const side = facePlaces[i] & SIDE, isFlush = facePlaces[i] & FLUSH;
			if (isFluid[block] && (isFlush || side === UP)) continue;
			if (!isFlush || !isOpaque[block] && !joinsItself[block] && !shapes.hides(faceQuads[i], side, block)) return false;
		}
		return true;
	};
	const hidden = new Map(), row = WIDE * height;

	for (let run = 0; run < filled.length; run += 3) {
		const block = filled[run + 2];
		if (block >= ROOM) continue;
		const column = filled[run] / height | 0, x = column % WIDE, z = column / WIDE | 0;
		if (x < 1 || x > SIZE || z < 1 || z > SIZE) continue;
		const lastFace = firstFace[block + 1], isWet = isFluid[block], bottom = column * height;
		if (!hidden.has(block)) hidden.set(block, hidesItself(block));
		const canSkip = hidden.get(block), first = filled[run], last = filled[run + 1] - 1;
		for (let cell = first; cell <= last; cell++) {
			if (canSkip && cell > first && cell < last && cells[cell - height] === block && cells[cell + height] === block
				&& cells[cell - row] === block && cells[cell + row] === block) continue;
			const y = cell - bottom, depth = isWet ? waterDepth(cell) : 0;
			let ownOutside = -1;
			for (let i = firstFace[block]; i < lastFace; i++) {
				const lies = facePlaces[i], side = lies & SIDE, isFlush = lies & FLUSH;
				const next = side === DOWN && y === 0 ? HIDDEN : side === UP && y === height - 1 ? AIR : cells[cell + step[side]];
				const quad = faceQuads[i];
				if (isWet && isFluid[next] && (isFlush || side === UP)) continue;
				if (isFlush && next !== AIR && (isOpaque[next] || joinsItself[block] && next === block
					|| next < ROOM && shapes.hides(quad, side, next))) continue;

				// A face on the edge of its block gets the light of the next block
				const lightX = isFlush ? x + SIDE_X[side] : x;
				const lightY = isFlush ? y + SIDE_Y[side] : y;
				const lightZ = isFlush ? z + SIDE_Z[side] : z;
				let outside = 1;
				if (!isFlush) {
					if (ownOutside < 0) ownOutside = isOutside(x, y, z);
					outside = ownOutside;
				} else if (next !== AIR) {
					outside = isOutside(lightX, lightY, lightZ);
				}
				const corners = !(lies & COVERS) ? NO_SHADE : shade.corners(shade.at(lightX, lightY, lightZ),
					shadeStep[alongAxis[quad]] * alongWay[quad], shadeStep[upAxis[quad]] * upWay[quad]);
				quads.add(quad, 0);
				places.add(cell, corners | skyline.light(lightX, lightY, lightZ, 2) << LIGHT | depth << DEPTH
					| (lies & CLEAR ? 1 : 0) << IS_CLEAR | outside << OUTSIDE);
			}
		}
	}
	return { quads: quads.used(), places: places.used() };
}

/** Puts the faces of each quad together. Returns them, and which of them belong to each quad, in the order they were met. */
function sortByQuad({ quads, places }, { counts }) {
	const met = [];
	for (let i = 0; i < quads.length; i += 2) {
		const quad = quads[i];
		if (!counts[quad]) met.push(quad);
		counts[quad] += 2;
	}
	const sorted = new Uint32Array(places.length);
	let end = 0;
	const groups = met.map(quad => {
		const from = end;
		end += counts[quad];
		counts[quad] = from;
		return { quad, from, to: end };
	});
	for (let i = 0; i < quads.length; i += 2) {
		const to = counts[quads[i]];
		sorted[to] = places[i];
		sorted[to + 1] = places[i + 1];
		counts[quads[i]] = to + 2;
	}
	for (const quad of met) counts[quad] = 0;
	return { places: sorted, groups };
}

/** Joins faces of one quad that lie side by side and look the same. `marks` is empty before and after. */
function joinFaces(places, from, to, quad, shapes, height, marks, add) {
	const joins = shapes.joins[quad], step = [height, 1, WIDE * height];
	const along = step[shapes.alongAxis[quad]], up = step[shapes.upAxis[quad]];
	for (let k = from; k < to; k += 2) marks[places[k]] = places[k + 1] + 1;
	for (let k = from; k < to; k += 2) {
		const cell = places[k], look = places[k + 1], mark = look + 1;
		if (!marks[cell]) continue;
		let w = 1, h = 1;
		if (joins & 1 && isEvenAlong(look & 255)) while (w < LONGEST && marks[cell + w * along] === mark) w++;
		if (joins & 2 && isEvenUp(look & 255)) while (h < LONGEST && isRow(marks, cell + h * up, along, w, mark)) h++;
		for (let j = 0; j < h; j++) for (let i = 0; i < w; i++) marks[cell + j * up + i * along] = 0;
		add(cell, look, w, h);
	}
}

function isRow(marks, from, step, length, mark) {
	for (let i = 0; i < length; i++) if (marks[from + i * step] !== mark) return false;
	return true;
}

/** Returns what turns a face of this quad into the two numbers for the graphics chip, and puts it into its list. */
function packer(quad, { height, lowest }, shapes, listFor) {
	// An edge that runs backwards starts at the far end
	const backAlong = shapes.alongWay[quad] < 0, backUp = shapes.upWay[quad] < 0;
	const alongAxis = shapes.alongAxis[quad], upAxis = shapes.upAxis[quad], at = [0, 0, 0];
	return (cell, look, w, h) => {
		const column = cell / height | 0;
		at[0] = column % WIDE;
		at[1] = cell - column * height;
		at[2] = column / WIDE | 0;
		if (backAlong) at[alongAxis] += w - 1;
		if (backUp) at[upAxis] += h - 1;
		listFor(quad, look).add((at[0] - 1 | at[2] - 1 << 6 | at[1] + lowest << 12 | (look & 255) << 21) >>> 0,
			(quad | w - 1 << 16 | h - 1 << 21 | (look >> LIGHT & 7) << 26 | (look >> DEPTH & 7) << 29) >>> 0);
	};
}

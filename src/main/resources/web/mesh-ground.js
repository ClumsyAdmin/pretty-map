// The land from far away: a flat top for every column, and walls down to lower neighbours.
import { SIZE, WIDE, readGround } from './piece.js';
import { EAST, FaceList, isOnEdge, NORTH, SOUTH, UP, WEST } from './mesh-parts.js';

const AROUND = [[-1, WEST], [1, EAST], [-WIDE, NORTH], [WIDE, SOUTH]];
/** Where two versions of the land meet, walls go down this far, so that no gap shows. */
const SKIRT = 12;

export function meshGround(bytes) {
	const { heights, red, green, blue } = readGround(bytes);
	const list = new FaceList();
	for (let z = 1; z <= SIZE; z++) {
		for (let x = 1; x <= SIZE; x++) {
			const i = z * WIDE + x;
			const y = heights[i];
			if (!y) continue;
			const colour = red[i] >> 3 << 11 | green[i] >> 2 << 5 | blue[i] >> 3;
			const place = x - 1 | z - 1 << 6 | y << 12;
			list.add((place | UP << 21) >>> 0, colour);
			for (const [step, side] of AROUND) {
				let low = heights[i + step];
				if (isOnEdge(side, x, z)) low = Math.max(1, Math.min(low, y - SKIRT));
				if (low && low < y) list.add((place | side << 21) >>> 0, colour | y - low << 16);
			}
		}
	}
	return { solid: list.used().slice(), clear: new Uint32Array(0) };
}

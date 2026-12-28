// What there is to tell about a line on the ground: how long it is, what it goes around, and how it goes up and down.
import { BOTTOM } from './heights.js';
import { between, blocksBeside, steepLandOf } from './marker-ground.js';

/** The page knows one height for so many blocks, so more looks than that find nothing new. And never more looks than MOST. */
const STEP = 8, MOST = 600;
/** Along a longer line nobody asks for heights: they would be megabytes. */
const LONGEST = 16_000;
/** Slopes are those over so many blocks. Heights come in steps of 2, and over fewer blocks each step would be a cliff. */
const STRETCH = 16;

const away = ([ax, az], [bx, bz]) => Math.hypot(bx - ax, bz - az);

/** The corners of a line, and the first one again when it is closed. */
export const cornersOf = (points, isClosed) => isClosed ? [...points, points[0]] : points;

export const lengthOf = corners => corners.slice(1).reduce((all, corner, i) => all + away(corners[i], corner), 0);

export function areaOf(points) {
	const twice = points.reduce((all, [x, z], i) => {
		const [nextX, nextZ] = points[(i + 1) % points.length];
		return all + x * nextZ - nextX * z;
	}, 0);
	return Math.abs(twice) / 2;
}

/** The corners, and places between them: x, z and how far along the line each is. Only the corners when it is too long. */
export function placesOn(corners) {
	const length = lengthOf(corners), step = length > LONGEST ? Infinity : Math.max(STEP, length / MOST), places = [];
	let along = 0;
	corners.forEach((corner, i) => {
		const last = corners[i - 1];
		if (last) {
			const far = away(last, corner), count = Math.max(1, Math.ceil(far / step));
			for (let k = 1; k < count; k++) {
				places.push([last[0] + (corner[0] - last[0]) * k / count, last[1] + (corner[1] - last[1]) * k / count, along + far * k / count]);
			}
			along += far;
		}
		places.push([...corner, along]);
	});
	return places;
}

/** All blocks whose heights have to be known for these places. */
export const blocksOf = places => places.flatMap(([x, z]) => blocksBeside(x, z));

/** Tells how high the land is anywhere, without steps. Where there is none it is the sea. */
export function groundOf(heights, sea) {
	const land = steepLandOf(heights), orSea = (x, z) => {
		const height = land(x, z);
		return height > BOTTOM ? height : sea;
	};
	return (x, z) => between(orSea, x, z);
}

/** The steepest slope along the line, up or down: how much of a block it rises with each block. */
export function steepestOf(places, heights) {
	const length = places.at(-1)[2], stretch = Math.min(STRETCH, length);
	let steepest = 0;
	for (let from = 0, to = 0; length > 0; from++) {
		while (to < places.length && places[to][2] - places[from][2] < stretch - 1e-6) to++;
		if (to === places.length) break;
		steepest = Math.max(steepest, Math.abs(heights[to] - heights[from]) / (places[to][2] - places[from][2]));
	}
	return steepest;
}

export const isTooLong = corners => lengthOf(corners) > LONGEST;

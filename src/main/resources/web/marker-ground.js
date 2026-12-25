// Lays a flat area on the ground: cuts it into small parts, and lifts each corner to the height there.

/** The page knows one height for so many blocks. */
const SPOT = 8;
/** Above the ground, as heights are only known roughly. */
const LIFT = 1.5;

/** @param parts corners of triangles, and pieces of line, as marker-shapes.js makes them */
export function layOnGround({ fills, lines }, groundAt) {
	const lift = ([x, , z]) => [x, between(groundAt, x, z) + LIFT, z], small = [];
	for (let i = 0; i < fills.length; i += 3) cut(fills[i], fills[i + 1], fills[i + 2], small);
	return { fills: small.map(lift), lines: lines.flatMap(split).map(ends => ends.map(lift)) };
}

const lengthOf = (a, b) => Math.hypot(a[0] - b[0], a[2] - b[2]);
const halfway = (a, b) => [(a[0] + b[0]) / 2, 0, (a[2] + b[2]) / 2];

/** Halves the longest side until all are short. Triangles side by side halve the side they share at the same place. */
function cut(a, b, c, out) {
	const ab = lengthOf(a, b), bc = lengthOf(b, c), ca = lengthOf(c, a), longest = Math.max(ab, bc, ca);
	if (longest <= SPOT) return void out.push(a, b, c);
	// The first side comes first: with two longest sides the triangle would be turned round forever
	if (longest !== ab) return longest === bc ? cut(b, c, a, out) : cut(c, a, b, out);
	const middle = halfway(a, b);
	cut(a, middle, c, out);
	cut(middle, b, c, out);
}

function split([a, b]) {
	if (lengthOf(a, b) <= SPOT) return [[a, b]];
	const middle = halfway(a, b);
	return [...split([a, middle]), ...split([middle, b])];
}

/** The height at a place, from the four known around it, so that there are no steps. */
function between(groundAt, x, z) {
	const place = v => Math.floor(v / SPOT - .5) * SPOT + SPOT / 2;
	const west = place(x), north = place(z), right = (x - west) / SPOT, down = (z - north) / SPOT;
	const across = at => groundAt(west, at) * (1 - right) + groundAt(west + SPOT, at) * right;
	return across(north) * (1 - down) + across(north + SPOT) * down;
}

// Finds what was clicked: first points, then lines, then areas, the smallest first.
const ZERO = 64, NEAR = .3;
const PLACES = { fill: 10, line: 14 };

/** All markers under a point of the screen, the best first. `slack` is how far off a finger or mouse may be. */
export function pick(x, y, slack, { signs, shapes, camera, middle, canvas }) {
	const { clientWidth: width, clientHeight: height } = canvas, lens = camera.d / camera.reach;
	const at = [middle[0] - camera.eye[0], ZERO - camera.eye[1], middle[1] - camera.eye[2]];
	const points = signs.map(marker => [marker, distanceToSign(marker.sign, x, y)]).filter(([, off]) => off <= slack);
	const ray = rayThrough(camera, x / width * 2 - 1, 1 - y / height * 2, width / height);
	const lines = [], areas = [];
	for (const marker of shapes) {
		const { shape: { reach: [cx, cy, cz, r], lines: parts, fills }, line, nearest = 0, farthest = Infinity } = marker;
		const far = Math.max(0, Math.hypot(cx + at[0], cy + at[1], cz + at[2]) - r) * lens;
		if (far < nearest || far > farthest) continue;
		if (line) {
			const off = distanceToLine(parts, at, camera.matrix, x, y, width, height) - (marker.width ?? 0) / 2;
			if (off <= slack) lines.push([marker, off]);
		} else if (isHit(fills, at, ray)) {
			areas.push([marker, r]);
		}
	}
	return [points, lines, areas].flatMap(found => found.sort((a, b) => a[1] - b[1]).map(([marker]) => marker));
}

function distanceToSign({ picture, label, box, labelBox }, x, y) {
	const away = ([left, top, right, bottom]) => Math.hypot(Math.max(left - x, 0, x - right), Math.max(top - y, 0, y - bottom));
	return Math.min(picture && box ? away(box) : Infinity, label && labelBox ? away(labelBox) : Infinity);
}

function rayThrough({ right, up, back, zoom }, a, b, shape) {
	return [0, 1, 2].map(i => right[i] * a * shape / zoom + up[i] * b / zoom - back[i]);
}

function distanceToLine(parts, at, m, x, y, width, height) {
	const project = (i, axis) => m[axis] * (parts[i] + at[0]) + m[axis + 4] * (parts[i + 1] + at[1])
		+ m[axis + 8] * (parts[i + 2] + at[2]) + m[axis + 12];
	let least = Infinity;
	for (let i = 0; i < parts.length; i += PLACES.line) {
		let a = [0, 1, 3].map(axis => project(i, axis)), b = [0, 1, 3].map(axis => project(i + 3, axis));
		if (a[2] < NEAR && b[2] < NEAR) continue;
		const cut = (from, to) => from.map((value, k) => value + (to[k] - value) * (NEAR - from[2]) / (to[2] - from[2]));
		if (a[2] < NEAR) a = cut(a, b);
		if (b[2] < NEAR) b = cut(b, a);
		const [ax, ay, bx, by] = [a, b].flatMap(([px, py, w]) => [(px / w + 1) / 2 * width, (1 - py / w) / 2 * height]);
		const dx = bx - ax, dy = by - ay;
		const share = Math.min(1, Math.max(0, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy || 1)));
		least = Math.min(least, Math.hypot(x - ax - dx * share, y - ay - dy * share));
	}
	return least;
}

/** Whether a ray from the eye goes through any of the triangles. */
function isHit(fills, at, [rx, ry, rz]) {
	const step = PLACES.fill;
	for (let i = 0; i < fills.length; i += step * 3) {
		const ax = fills[i] + at[0], ay = fills[i + 1] + at[1], az = fills[i + 2] + at[2];
		const ux = fills[i + step] + at[0] - ax, uy = fills[i + step + 1] + at[1] - ay, uz = fills[i + step + 2] + at[2] - az;
		const vx = fills[i + step * 2] + at[0] - ax, vy = fills[i + step * 2 + 1] + at[1] - ay;
		const vz = fills[i + step * 2 + 2] + at[2] - az;
		const px = ry * vz - rz * vy, py = rz * vx - rx * vz, pz = rx * vy - ry * vx;
		const size = ux * px + uy * py + uz * pz;
		if (Math.abs(size) < 1e-9) continue;
		const s = -(ax * px + ay * py + az * pz) / size;
		if (s < 0 || s > 1) continue;
		const qx = -(ay * uz - az * uy), qy = -(az * ux - ax * uz), qz = -(ax * uy - ay * ux);
		const t = (rx * qx + ry * qy + rz * qz) / size;
		if (t >= 0 && s + t <= 1 && vx * qx + vy * qy + vz * qz > 0 === size > 0) return true;
	}
	return false;
}

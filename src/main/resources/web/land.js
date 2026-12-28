// Finds the land under a point of the window.
import { BOTTOM, GROUND } from './heights.js';

/** No land is higher than this. */
const HIGHEST = 320;
/** So many looks along the line from the eye find the land it meets first, and so many more find where. */
const LOOKS = 200, CLOSER = 10;

/** The x and z of the land under a point of the window, also on hills. Buildings do not count. Null in the sky. */
export function placeAt(clientX, clientY, heightAt = (x, z) => view.heightAt(x, z, GROUND)) {
	const ground = view.ground(clientX, clientY);
	if (!ground) return null;
	const eye = view.eye(), to = [ground[0], view.cam.y - BOTTOM, ground[1]];
	const at = share => eye.map((from, i) => from + (to[i] - from) * share);
	const shareAt = height => (height - BOTTOM - eye[1]) / (to[1] - eye[1]);
	const isInside = share => {
		const [x, y, z] = at(share);
		return y + BOTTOM < heightAt(x, z);
	};
	let above = Math.max(0, shareAt(HIGHEST)), step = (shareAt(BOTTOM) - above) / LOOKS;
	for (let i = 0; i < LOOKS; i++, above += step) {
		if (!isInside(above + step)) continue;
		for (let j = 0; j < CLOSER; j++) {
			step /= 2;
			if (!isInside(above + step)) above += step;
		}
		const [x, , z] = at(above + step);
		return [x, z];
	}
	return ground;
}

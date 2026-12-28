// Makes the finished picture dark, but not where lamps shine. relief.js loads it once somebody wants to see the night.
import { copyDepth, paintOver, PLACE, setPlace, WHOLE } from './city-depth.js';
import { wayAround } from './globe.js';
import { makeProgramAside } from './graphics.js';
import { cellOf, KEPT_CELLS, Lamps, LEVELS } from './lamps.js';

const SHADERS = {
	vertex: WHOLE,
	fragment: `${PLACE}
precision highp usampler2DArray;
uniform usampler2DArray lamps;
uniform ivec2 corners[${LEVELS}];   // the first cells that are kept of each level
uniform vec2 world;                 // where the middle of the world is
uniform float around;               // so many blocks lead once around a planet, or 0
uniform float finest;               // the first level there is
out vec4 result;

const vec3 NIGHT = vec3(.27, .33, .50), SKY = vec3(.16, .20, .32), LAMP = vec3(1.1, .88, .55);

/** The light of the land beside a place, less one for each block that is higher or lower, as in the game. */
float lightAt(ivec2 cell, int level, float height, float slack) {
	ivec2 inside = cell - corners[level];
	if (any(lessThan(inside, ivec2(0))) || any(greaterThanEqual(inside, ivec2(${KEPT_CELLS})))) return 0.;
	uint lamp = texelFetch(lamps, ivec3(cell & ${KEPT_CELLS - 1}, level), 0).x;
	return max(0., float(lamp & 15u) - max(0., abs(height - float(lamp >> 4u) * 2. - 1.) - slack));
}

float lightOf(int level, vec2 onMap, float height) {
	float wide = ${cellOf(0).toFixed(1)} * float(1 << 2 * level);
	vec2 at = onMap / wide - .5, share = fract(at);
	ivec2 cell = ivec2(floor(at));
	return mix(mix(lightAt(cell, level, height, wide), lightAt(cell + ivec2(1, 0), level, height, wide), share.x),
		mix(lightAt(cell + ivec2(0, 1), level, height, wide), lightAt(cell + 1, level, height, wide), share.x), share.y);
}

void main() {
	float depth = texelFetch(depths, ivec2(gl_FragCoord.xy), 0).x;
	bool isSky = depth == 1.;
	vec2 place = floor(gl_FragCoord.xy) + spot, lens = place * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	float far = distanceOf(min(depth, .9999999)), height = heightOf(depth, place);
	vec2 onMap = eye.xz + unbend(ray * far);
	// The chip works these out from pixels beside each other, so before anything ends early
	vec3 here = vec3(onMap.x, height, onMap.y), side = cross(dFdx(here), dFdy(here));
	if (isSky) {
		result = vec4(SKY, 1);
		return;
	}
	if (around > 0.) onMap.x -= round(onMap.x / around) * around;
	// What falls on a wall is the light of the land before it
	float steep = length(side);
	if (steep > 0.) onMap += side.xz / steep * (dot(side, ray) > 0. ? -1.5 : 1.5);
	float rough = clamp(log2(pixel * far / 1.5) / 2., finest, ${(LEVELS - 1).toFixed(1)});
	int level = int(rough);
	float light = isOpenSea(depth, place) ? 0. : lightOf(level, onMap + world, height);
	if (fract(rough) > 0. && level < ${LEVELS - 1} && !isOpenSea(depth, place)) light = mix(light, lightOf(level + 1, onMap + world, height), fract(rough));
	float fog = clamp((length(ray) * far - fogFrom) / fogFrom, 0., 1.);
	result = vec4(min(vec3(1), mix(NIGHT, SKY, fog) + LAMP * pow(light / 15., 1.1) * (1. - .85 * fog)), 1);
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeNightPainter(gl) {
	return new NightPainter(gl, await makeProgramAside(gl, SHADERS));
}

class NightPainter {
	#gl;
	#program;
	/** The lamps of one world. */
	#lamps = null;
	#folder;

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
	}

	draw(camera, about, depths) {
		const gl = this.#gl, { program, at } = this.#program, around = wayAround(about), [middleX, middleZ] = about.middle;
		if (this.#folder !== about.folder) this.rest();
		this.#folder = about.folder;
		this.#lamps ??= new Lamps(gl, about.folder);
		const x = around ? camera.nearest(camera.x, middleX) : camera.x;
		gl.useProgram(program);
		setPlace(gl, at, camera, about, depths);
		gl.uniform1i(at.lamps, this.#lamps.keepAround(x, camera.z, camera.blocksPerPixel));
		gl.uniform2iv(at['corners[0]'], this.#lamps.corners);
		gl.uniform2f(at.world, middleX, middleZ);
		gl.uniform1f(at.around, around);
		gl.uniform1f(at.finest, this.#lamps.finest);
		// Colours below times these
		paintOver(gl, gl.ZERO, gl.SRC_COLOR);
	}

	/** Gives the memory back until the next picture. */
	rest() {
		this.#lamps?.close();
		this.#lamps = null;
	}
}

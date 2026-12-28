// Paints how high things are over the finished picture of the city. Its depth says where each pixel lies, so the city
// itself knows nothing of this. relief.js loads it once somebody wants to see it.
import { findSpot } from './depth-spot.js';
import { setBall } from './globe.js';
import { makeProgramAside } from './graphics.js';
import { BOTTOM } from './heights.js';
import { seaBelow } from './painter.js';
import { UNBEND } from './shaders.js';

/** Textures 0 to 5 belong to others. film.js has its copies at 6 as well, but never at the same time. */
const DEPTH_UNIT = 6;
/** The open sea of painter.js begins so far inside the edge of the world. */
const SEA_INSIDE = 20;
/** Where colours begin between islands, which have no sea. */
const ISLANDS = 48;
/** From low to high. They also get lighter, so that they can be told apart without seeing all colours. */
const COLOURS = [[.33, .24, .56], [.23, .32, .55], [.13, .57, .55], [.44, .8, .35], [.99, .91, .15]];

const SHADERS = {
	vertex: `#version 300 es
void main() {
	gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 4. - 1., 0, 1);
}`,
	fragment: `#version 300 es
precision highp float;
precision highp sampler2D;
${UNBEND}
uniform sampler2D depths;
uniform vec4 lookAt;     // turns a place in the picture into its direction: xy times it, zw added
uniform vec2 spot;       // the place in a pixel that its depth belongs to
uniform vec3 right, up, back;
uniform vec3 eye;        // x and z from the middle of the world, y from its bottom
uniform vec2 ends;       // the nearest and the farthest the picture reaches
uniform vec3 middle;     // how far away the middle of the picture is, its depth, and its height
uniform vec3 top;        // of the ball, where the camera looks: x and z from the eye, y from the bottom of the world
uniform float below;     // so much farther away than it looks lies the open sea of the ball, as in painter.js
uniform float dip;       // so many blocks too low is the sea of the ball, as its faces are flat
uniform float fogFrom;
uniform float pixel;     // how wide a pixel of the page is, one block away
uniform float width;     // of a line, in pixels
uniform float sea, land, bottom;
uniform vec2 half_;      // of a map with corners
uniform float base;      // where the colours begin
uniform bool hasSea;     // what lies there keeps its own colour
uniform bool colours, lines;
uniform float level;     // of the water, or 0
uniform vec3 ramp[${COLOURS.length}];
out vec4 result;

/** How far away something of this depth is. Close to 1, where most of it lies, 1 - depth is exact. */
float distanceOf(float depth) {
	return ends.x * ends.y / ((1. - depth) * ends.y + depth * ends.x);
}

/**
 * Whether it is the sea that painter.js draws where there are no pieces. Its depth does not say how high it is: on the flat
 * map it lies behind everything, and on the ball it belongs to the middle of the pixel, which near the edge is far off.
 */
bool isOpenSea(float depth, vec2 place) {
	if (curve == 0.) return depth > .999999;
	vec2 lens = (floor(place) + .5) * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back, way = normalize(ray);
	float along = dot(way, centre), past = length(centre - way * along), radius = 1. / curve;
	float far = along - sqrt(max(0., (radius - past) * (radius + past))) + below;
	return abs(distanceOf(depth) * length(ray) - far) < 1.;
}

/**
 * From far above, the eye and the ground are both a hundred thousand blocks away, and their difference would be rough.
 * So this counts from the middle of the picture, which lies as deep as most of the rest.
 */
float heightOf(float depth, vec2 place) {
	if (isOpenSea(depth, place)) return sea;
	float far = distanceOf(depth), beyond = far * middle.x * (depth - middle.y) * (ends.y - ends.x) / (ends.x * ends.y);
	vec2 lens = place * lookAt.xy + lookAt.zw;
	float height = middle.z - back.y * beyond + up.y * lens.y * far;
	if (curve == 0.) return height;
	// How far it is from the middle of the ball, less its radius, but without ever working out two numbers of that size
	vec3 from = (right * lens.x + up * lens.y - back) * far - top;
	from.y = height - top.y;
	height = top.y + (2. * from.y + curve * dot(from, from)) / (1. + length(vec3(0, 1, 0) + curve * from)) / relief;
	return hasSea && height < sea ? min(sea, height + dip) : height;
}

/** A layer of colour over what is there. */
void lay(vec3 colour, float much) {
	result = vec4(colour * much, much) + result * (1. - much);
}

/** The height as it counts for lines. The sea is all of one height, also where rough cells have it a block higher or lower. */
float evened(float height) {
	return (hasSea && height > sea - 3.5 && height < sea + 1. ? sea + 1. : height) - bottom + .44;
}

/** How much of a line runs between here and the next pixel. Whole and half blocks are never right on it. */
float lineTo(ivec2 way, float height, float steps) {
	ivec2 at = clamp(ivec2(gl_FragCoord.xy) + way, ivec2(0), textureSize(depths, 0) - 1);
	float depth = texelFetch(depths, at, 0).x;
	if (depth == 1.) return 0.;
	float other = evened(heightOf(depth, vec2(at) + spot)), here = evened(height);
	float line = floor(max(here, other) / steps) * steps;
	if (line <= min(here, other)) return 0.;
	return clamp(width / 2. + .5 - (line - here) / (other - here), 0., 1.);
}

float linesOf(float height, float steps) {
	return max(max(lineTo(ivec2(1, 0), height, steps), lineTo(ivec2(-1, 0), height, steps)),
		max(lineTo(ivec2(0, 1), height, steps), lineTo(ivec2(0, -1), height, steps)));
}

void main() {
	float depth = texelFetch(depths, ivec2(gl_FragCoord.xy), 0).x;
	if (depth == 1.) discard;   // the sky
	vec2 place = floor(gl_FragCoord.xy) + spot, lens = place * lookAt.xy + lookAt.zw;
	vec3 ray = right * lens.x + up * lens.y - back;
	bool isOpen = isOpenSea(depth, place);
	if (isOpen && !hasSea) discard;
	float far = isOpen && curve == 0. ? (sea - eye.y) / min(ray.y, -.0001) : distanceOf(depth);
	float height = heightOf(depth, place), blocks = length(ray) * far;
	vec2 onMap = eye.xz + unbend(ray * far);
	bool isInside = isOpen && curve == 0. || half_.x > 0. ? all(lessThan(abs(onMap), half_)) : length(onMap) < land;
	if (hasSea && !isInside && height < sea + (curve > 0. ? 1. : -1.5)) discard;   // the sea around the world
	result = vec4(0);

	if (colours) {
		float high = sqrt(clamp((height - base) / 180., 0., 1.)) * ${(COLOURS.length - 1).toFixed(1)};
		int one = min(int(high), ${COLOURS.length - 2});
		float much = hasSea ? smoothstep(0., 1.5, max(height - sea - 1.1, sea - 2. - height)) : 1.;
		lay(mix(ramp[one], ramp[one + 1], high - float(one)), .62 * much);
	}
	if (lines) {
		// Farther away, and where the land is seen from the side, every other line fades until only twice the step is left
		float finer = max(0., log2(pixel * far * 6. / max(.2, -ray.y / length(ray)) / 5.));
		float steps = 5. * exp2(floor(finer));
		float much = max(linesOf(height, steps) * (1. - fract(finer)), linesOf(height, steps * 2.));
		lay(vec3(.1, .06, .03), .75 * much);
	}
	if (level > 0.) {
		// The surface of water lies a little below the top of its block. Rough cells may have the sea a block higher, so it
		// keeps its own colour until it has risen by two. The land beside it shows the first block already.
		// From afar both are of the same height
		float under = level - .11 - height, deep = 1. - exp(-under / 14.);
		bool isSea = level < sea + 1.5 && height > sea - 1.5 && height < sea + (pixel * far > 2. ? .05 : -.05);
		if (under > .05 && !isSea) lay(mix(vec3(.3, .72, .98), vec3(.02, .1, .42), deep), mix(.6, .88, deep));
	}
	result *= 1. - .85 * clamp((blocks - fogFrom) / fogFrom, 0., 1.);
	if (result.a == 0.) discard;
}`,
};

/** Takes a moment, in which the page goes on drawing. */
export async function makeReliefPainter(gl) {
	return new ReliefPainter(gl, await makeProgramAside(gl, SHADERS));
}

class ReliefPainter {
	#gl;
	#program;
	/** Where in a pixel its depth comes from, by how many points it has. */
	#spots = [];

	constructor(gl, program) {
		this.#gl = gl;
		this.#program = program;
	}

	/** `sea` is the height that the sea rises to, or null. */
	draw(camera, film, city, about, { colours, lines, sea }) {
		const gl = this.#gl, { program, at } = this.#program, { width, height } = gl.canvas;
		const spot = this.#spots[film.points] ??= findSpot(gl, film.points, DEPTH_UNIT);
		// Water and glass hide nothing on the film. Here they count, as the land does
		const depths = film.copyDepth(() => city.drawClearDepth(moved(camera, spot, width, height)));
		const { eye, near, far, reach, back, right, up } = camera, lens = 1 / camera.zoom, { ball } = camera, hasSea = about.kind !== 'floating';
		const density = width / gl.canvas.clientWidth, pixel = 2 * lens / height;
		gl.useProgram(program);
		gl.activeTexture(gl.TEXTURE0 + DEPTH_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, depths);
		gl.uniform1i(at.depths, DEPTH_UNIT);
		gl.uniform4f(at.lookAt, pixel, pixel, -width / height * lens, -(1 + camera.lift) * lens);
		gl.uniform2fv(at.spot, spot);
		gl.uniform3fv(at.right, right);
		gl.uniform3fv(at.up, up);
		gl.uniform3fv(at.back, back);
		gl.uniform3f(at.eye, eye[0] - about.middle[0], eye[1], eye[2] - about.middle[1]);
		gl.uniform2f(at.ends, near, far);
		gl.uniform3f(at.middle, reach, (far - near * far / reach) / (far - near), eye[1] - back[1] * reach);
		setBall(gl, at, ball);
		gl.uniform3f(at.top, camera.x - eye[0], about.sea - BOTTOM - 3, camera.z - eye[2]);
		gl.uniform1f(at.below, ball ? seaBelow(camera) : 0);
		gl.uniform1f(at.dip, ball ? seaBelow(camera) * 2 / ball.relief : 0);
		gl.uniform1f(at.fogFrom, camera.fogFrom);
		gl.uniform1f(at.pixel, pixel * density);
		gl.uniform1f(at.width, Math.max(1, density));
		gl.uniform1f(at.sea, about.sea - BOTTOM);
		gl.uniform1f(at.bottom, -BOTTOM);
		gl.uniform1f(at.land, about.radius - SEA_INSIDE);
		// A planet has no end to the west and east
		gl.uniform2f(at.half_, about.half ? camera.isPlanet ? 1e9 : about.half[0] - SEA_INSIDE : 0, about.half ? about.half[1] - SEA_INSIDE : 0);
		gl.uniform1f(at.base, (hasSea ? about.sea : ISLANDS) - BOTTOM);
		gl.uniform1i(at.hasSea, hasSea);
		gl.uniform1i(at.colours, colours);
		gl.uniform1i(at.lines, lines);
		gl.uniform1f(at.level, sea === null ? 0 : sea - BOTTOM);
		gl.uniform3fv(at['ramp[0]'], COLOURS.flat());
		gl.bindVertexArray(null);
		gl.disable(gl.DEPTH_TEST);
		gl.disable(gl.CULL_FACE);
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
		gl.drawArrays(gl.TRIANGLES, 0, 3);
		gl.disable(gl.BLEND);
		gl.enable(gl.CULL_FACE);
		gl.enable(gl.DEPTH_TEST);
	}
}

/** The same camera, but the middle of each pixel shows what lies at that spot of it. */
function moved(camera, spot, width, height) {
	const matrix = [...camera.matrix], [x, y] = [(spot[0] * 2 - 1) / width, (spot[1] * 2 - 1) / height];
	for (let i = 0; i < 16; i += 4) {
		matrix[i] -= x * matrix[i + 3];
		matrix[i + 1] -= y * matrix[i + 3];
	}
	return Object.create(camera, { matrix: { value: matrix }, westOf: { value: (...place) => camera.westOf(...place) } });
}

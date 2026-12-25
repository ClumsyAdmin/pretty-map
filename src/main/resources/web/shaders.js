// What the graphics chip does with the faces from the mesh files. Each face is two numbers, taken apart here.
const START = `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 at;   // the corner of the piece, relative to the eye
`;

// The faces of a piece lie in a texture, and four corners in a row belong to one face. That draws almost twice as fast
// as one small instance for each face
const FACE = `
precision highp usampler2D;
uniform usampler2D faces;
uniform int first;   // where the faces of this call begin

uvec2 readFace() {
	int i = first + (gl_VertexID >> 2), wide = textureSize(faces, 0).x;
	return texelFetch(faces, ivec2(i % wide, i / wide), 0).xy;
}
`;

const FRAGMENT_START = `#version 300 es
precision highp float;
precision highp int;
precision highp sampler2DArray;
uniform float fogFrom;
out vec4 result;

vec3 fog(vec3 colour, vec3 place) {
	float far = clamp((length(place) - fogFrom) / fogFrom, 0., 1.);
	return mix(colour, vec3(.663, .804, .918), far * .85);
}
`;

// One version of a place fades into the other through a fine grain: every point belongs to exactly one of them.
// A piece shows those points whose grain lies between what finer pieces show already and its own amount
const FADE = `
uniform float amount;

float grain() {
	return fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(.06711056, .00583715))));
}
`;

const GONE = `
uniform bool hasGone;
uniform vec4 gone[16];   // what finer pieces show, for each of the 8 x 8 squares of a piece

float goneAt(vec2 cell) {   // from 0 to 64
	ivec2 square = clamp(ivec2(cell) / 8, 0, 7);
	return hasGone ? gone[square.y * 2 + square.x / 4][square.x % 4] : 0.;
}
`;

const LIGHT = `
vec3 lightOf(int side, float corner, float sky) {
	float direction = side == 3 ? 1. : side == 2 ? .55 : side < 2 ? (side == 0 ? .66 : .78) : (side == 5 ? .9 : .72);
	return direction * mix(.55, 1., corner) * mix(vec3(.42, .46, .55), vec3(1.04, 1.02, .98), sky);
}
`;

/** Real blocks with their pictures. */
export const BLOCKS = {
	vertex: START + FACE + LIGHT + `
uniform sampler2D quads;
uniform vec3 tints[8];
out vec2 uv;
flat out float picture;
flat out float depth;   // of water, from 0 to 1
flat out float glass;
out vec3 light;
out vec3 place;

void main() {
	uvec2 face = readFace();
	int quad = int(face.y & 65535u);
	ivec2 from = ivec2(quad % 400 * 5, quad / 400);
	vec4 a = texelFetch(quads, from, 0);
	vec4 b = texelFetch(quads, from + ivec2(1, 0), 0);
	vec4 c = texelFetch(quads, from + ivec2(2, 0), 0);
	vec4 d = texelFetch(quads, from + ivec2(3, 0), 0);
	vec4 e = texelFetch(quads, from + ivec2(4, 0), 0);
	vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1 & 1);
	vec2 size = vec2(float(face.y >> 16 & 31u) + 1., float(face.y >> 21 & 31u) + 1.);
	vec2 k = corner * size;

	vec3 block = vec3(face.x & 63u, face.x >> 12 & 511u, face.x >> 6 & 63u);
	place = a.xyz + b.xyz * k.x + c.xyz * k.y + block + at;
	gl_Position = matrix * vec4(place, 1);
	gl_Position.z -= e.z * gl_Position.w * 3e-6;   // an overlay lies just before its block

	vec2 start = vec2(a.w, b.w), along = vec2(c.w, d.x), up = d.yz;
	uv = start + (along - start) * k.x + (up - start) * k.y;
	picture = d.w;
	depth = float(face.y >> 29) / 7.;
	glass = e.w;
	float open = float(face.x >> uint(21 + 2 * (gl_VertexID & 3)) & 3u) / 3.;
	light = tints[int(e.x)] * lightOf(int(e.y), open, float(face.y >> 26 & 7u) / 6.);
}`,
	fragment: FRAGMENT_START + FADE + `
uniform sampler2DArray pictures;
uniform float clear;   // 1 while glass and water are drawn
uniform float lens;
in vec2 uv;
flat in float picture;
flat in float depth;
flat in float glass;
in vec3 light;
in vec3 place;

const vec3 PANE = vec3(.47, .60, .70), DEEP = vec3(.145, .408, .447);

void main() {
	if (clear == 0. && grain() >= amount) discard;
	vec4 colour = texture(pictures, vec3(uv, picture));
	// From afar windows are closed, and the rooms behind them are left out
	float shut = glass * smoothstep(95., 140., length(place) * lens);
	vec3 lit = mix(light, max(light, vec3(.62, .64, .68)), shut);
	if (clear == 0.) {
		if (shut > grain()) {
			colour.rgb = mix(PANE, colour.rgb, colour.a);
			colour.a = 1.;
		}
		colour.a = clamp((colour.a - .4) / max(fwidth(colour.a), .001) + .5, 0., 1.);
		if (colour.a <= 0.) discard;
	} else if (colour.a < .02) {
		discard;
	}
	colour.a = mix(colour.a, .96, shut);
	vec3 shown = mix(colour.rgb, PANE, .28 * shut) * lit;
	if (depth > 0.) {
		shown = mix(shown, DEEP, min(1., depth * 1.15));
		colour.a = mix(colour.a, .97, sqrt(depth));
	}
	if (clear == 1.) colour.a *= amount;
	result = vec4(fog(shown, place), colour.a);
}`,
};

/** Cells of 2 or 4 blocks, each in one colour. */
export const CELLS = {
	vertex: START + FACE + LIGHT + `
uniform float cell;
out vec3 colour;
out vec3 place;
out vec2 inPiece;

void main() {
	uvec2 face = readFace();
	int side = int(face.x >> 21 & 7u);
	float s = float(gl_VertexID & 1), t = float(gl_VertexID >> 1 & 1);
	float w = float(face.y >> 16 & 31u) + 1., h = float(face.y >> 21 & 31u) + 1.;
	vec3 corner;
	vec2 inward = vec2(0);   // half a cell back from the face, to know which cell it belongs to
	if (side == 3) corner = vec3(s * w, 1, (1. - t) * h);
	else if (side == 2) corner = vec3(s * w, 0, t * h);
	else if (side == 5) { corner = vec3(s * w, t * h, 1); inward = vec2(0, .5); }
	else if (side == 4) { corner = vec3((1. - s) * w, t * h, 0); inward = vec2(0, -.5); }
	else if (side == 1) { corner = vec3(1, t * h, (1. - s) * w); inward = vec2(.5, 0); }
	else { corner = vec3(0, t * h, s * w); inward = vec2(-.5, 0); }

	uvec3 from = uvec3(face.x & 63u, face.x >> 12 & 511u, face.x >> 6 & 63u);
	place = (vec3(from) + corner) * cell + at;
	inPiece = vec2(from.xz) + corner.xz - inward;
	gl_Position = matrix * vec4(place, 1);

	float open = float(face.x >> uint(24 + 2 * (gl_VertexID & 3)) & 3u) / 3.;
	vec3 own = vec3(face.y >> 10 & 31u, face.y >> 5 & 31u, face.y & 31u) / 31.;
	colour = own * lightOf(side, open, float(face.y >> 26 & 7u) / 6.);
}`,
	fragment: FRAGMENT_START + FADE + GONE + `
in vec3 colour;
in vec3 place;
in vec2 inPiece;

void main() {
	float g = grain();
	if (g >= amount || g < goneAt(inPiece)) discard;
	result = vec4(fog(colour, place), 1);
}`,
};

/** The land from far away: tops and walls of columns. */
export const COLUMNS = {
	vertex: START + FACE + GONE + `
uniform float cell;
out vec3 colour;
out vec3 place;
flat out float goneHere;

void main() {
	uvec2 face = readFace();
	int side = int(face.x >> 21 & 7u);
	vec2 s = vec2(gl_VertexID & 1, gl_VertexID >> 1 & 1);
	float down = (s.y - 1.) * float(face.y >> 16 & 511u);
	vec3 top = vec3(face.x & 63u, 0, face.x >> 6 & 63u) * cell + vec3(0, float(face.x >> 12 & 511u), 0);
	vec3 corner;
	if (side == 3) corner = vec3(s.x, 0, 1. - s.y) * cell;
	else if (side == 0) corner = vec3(0, down, s.x * cell);
	else if (side == 1) corner = vec3(cell, down, (1. - s.x) * cell);
	else if (side == 4) corner = vec3((1. - s.x) * cell, down, 0);
	else corner = vec3(s.x * cell, down, cell);
	place = top + corner + at;

	goneHere = goneAt(vec2(face.x & 63u, face.x >> 6 & 63u));
	gl_Position = goneHere == 1. ? vec4(0, 0, 2, 1) : matrix * vec4(place, 1);

	vec3 own = vec3(face.y >> 11 & 31u, face.y >> 5 & 63u, face.y & 31u) / vec3(31, 63, 31);
	colour = own * (side == 3 ? 1. : side == 0 ? .6 : side == 1 ? .72 : side == 5 ? .82 : .66);
}`,
	fragment: FRAGMENT_START + FADE + `
in vec3 colour;
in vec3 place;
flat in float goneHere;

void main() {
	float g = grain();
	if (g >= amount || g < goneHere) discard;
	result = vec4(fog(colour, place), 1);
}`,
};

/** The open sea around the map. */
export const SEA = {
	vertex: START + `
out vec3 place;

void main() {
	vec2 s = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1.;
	place = vec3(s.x * 60000., at.y, -s.y * 60000.);
	gl_Position = matrix * vec4(place, 1);
}`,
	fragment: FRAGMENT_START + `
uniform vec2 middle;
uniform float land;
in vec3 place;

void main() {
	if (distance(place.xz, middle) < land) discard;
	result = vec4(fog(vec3(.145, .396, .439), place), 1);
}`,
};

// What the graphics chip does with the faces from the mesh files. Each face is two numbers, taken apart here.
import { ALONG, SQUASH } from './waters.js';

// The chip has to keep everything that a corner hands to the pixels (`out`), for millions of corners and several pictures
// at once. That is most of its memory, so a corner hands over as little as possible, and packs it into one number.
/** How the world is curved into a ball. */
const CURVE = `
// globe.js says what these are. All places are relative to the eye
uniform float curve;     // 1 through the radius of the ball, or 0 while the world is flat
uniform float isWhole;
uniform float relief;    // how much of their height mountains keep
uniform vec3 pole;
uniform vec3 centre;
uniform mat3 roll;
`;

/** Curves the world into a ball. */
export const BEND = `${CURVE}
vec3 bend(vec3 place) {
	if (curve == 0.) return place;
	vec3 from = place - pole, up;
	vec2 angle = from.xz * curve;
	if (isWhole == 1.) {
		up = vec3(sin(angle.x) * cos(angle.y), cos(angle.x) * cos(angle.y), sin(angle.y));
	} else {
		// sin(far) / far and cos(far) without a root: the land reaches less than one radian from the pole, and this is exact there
		float far = dot(angle, angle);
		float share = 1. - far / 6. * (1. - far / 20. * (1. - far / 42. * (1. - far / 72.)));
		up = vec3(angle * share, 1. - far / 2. * (1. - far / 12. * (1. - far / 30. * (1. - far / 56. * (1. - far / 90.))))).xzy;
	}
	return centre + roll * up * (1. / curve + from.y * relief);
}
`;

/** The other way round: over which x and z of the flat map a place lies. */
export const UNBEND = `${CURVE}
vec2 unbend(vec3 place) {
	if (curve == 0.) return place.xz;
	vec3 up = normalize(place - centre) * roll;
	if (isWhole == 1.) return pole.xz + vec2(atan(up.x, up.y), asin(clamp(up.z, -1., 1.))) / curve;
	float far = length(up.xz);
	return pole.xz + (far > 0. ? up.xz / far * atan(far, up.y) / curve : vec2(0));
}
`;

const START = `#version 300 es
precision highp float;
precision highp int;
uniform mat4 matrix;
uniform vec3 at;   // the corner of the piece, relative to the eye
${BEND}`;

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

export const FRAGMENT_START = `#version 300 es
precision highp float;
precision highp int;
precision highp sampler2DArray;
uniform float fogFrom;
uniform vec3 skyColour;
uniform vec3 daylight;
uniform vec4 lookAt;   // turns the place of a pixel into its direction: xy times it, zw added
out vec4 result;

/** How far away a pixel is, in blocks. */
float distanceOf() {
	return length(vec3(gl_FragCoord.xy * lookAt.xy + lookAt.zw, 1)) / gl_FragCoord.w;
}

vec3 fog(vec3 colour, float most) {
	float far = clamp((distanceOf() - fogFrom) / fogFrom, 0., 1.);
	return mix(colour * daylight, skyColour, far * most);
}

vec3 fog(vec3 colour) {
	return fog(colour, .85);
}
`;

// One version of a place fades into the other through a fine grain: every point belongs to exactly one of them.
// A piece shows those points whose grain lies between what finer pieces show already and its own amount
export const FADE = `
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

export const LIGHT = `
vec3 lightFrom(float direction, float corner, float sky) {
	return direction * mix(.55, 1., corner) * mix(vec3(.42, .46, .55), vec3(1.04, 1.02, .98), sky);
}

vec3 lightOf(int side, float corner, float sky) {
	return lightFrom(side == 3 ? 1. : side == 2 ? .55 : side < 2 ? (side == 0 ? .66 : .78) : (side == 5 ? .9 : .72), corner, sky);
}
`;

/** Rough cells of water stand a little higher than the fine water beside them. In the shade, that step would be a dark line.
From near by deep water shows no shade of what floats above it, so from afar it has none either. */
const WATERY = `
uniform mat4 waters;   // of waters.js

float watery(vec3 own) {
	const vec3 along = vec3(${ALONG});
	vec3 squashed = own - ${SQUASH} * dot(own, along) * along;
	vec4 far = waters * vec4(squashed, 1) + dot(squashed, squashed);
	return 1. - smoothstep(.04, .1, sqrt(max(0., min(min(far.x, far.y), min(far.z, far.w)))));
}
`;

/** Real blocks with their pictures. */
const blocks = tintOf => ({
	vertex: START + FACE + `
uniform sampler2D quads;
centroid out vec2 uv;   // never past the end of its part of a picture
out float open;
flat out uint kind;   // from the lowest bit: picture 16, tint 3, side 3, light of the sky 3, depth of water 3, glass 1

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
	gl_Position = matrix * vec4(bend(a.xyz + b.xyz * k.x + c.xyz * k.y + block + at), 1);
	gl_Position.z -= e.z * gl_Position.w * 3e-6;   // an overlay lies just before its block

	vec2 start = vec2(a.w, b.w), along = vec2(c.w, d.x), up = d.yz;
	uv = start + (along - start) * k.x + (up - start) * k.y;
	open = float(face.x >> uint(21 + 2 * (gl_VertexID & 3)) & 3u) / 3.;
	kind = uint(d.w) | uint(e.x) << 16 | uint(e.y) << 19 | (face.y >> 26 & 7u) << 22 | (face.y >> 29) << 25 | uint(e.w) << 28;
}`,
	fragment: FRAGMENT_START + FADE + LIGHT + `
uniform sampler2DArray pictures;
uniform float clear;   // 1 while glass and water are drawn
uniform float lens;
uniform vec3 tints[8];   // 1 to 3 are what the biome paints grass, leaves and water with
centroid in vec2 uv;
in float open;
flat in uint kind;

const vec3 PANE = vec3(.47, .60, .70), SKY = vec3(.663, .804, .918);

${tintOf}
void main() {
	// Glass and water as well: laid over what stands in for them they would be there twice, and too bright
	if (grain() >= amount) discard;
	vec4 colour = texture(pictures, vec3(uv, float(kind & 65535u)));
	int painted = int(kind >> 16 & 7u);
	vec3 tint = tintOf(painted);
	vec3 light = tint * lightOf(int(kind >> 19 & 7u), open, float(kind >> 22 & 7u) / 6.);
	float depth = float(kind >> 25 & 7u) / 7., glass = float(kind >> 28);
	// From afar windows are closed, and the rooms behind them are left out
	float shut = glass * smoothstep(95., 140., distanceOf() * lens);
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
	if (depth > 0. && painted == 3) {   // lava has a depth too
		shown = mix(shown, .65 * tint, min(1., depth * 1.15));
		colour.a = mix(colour.a, .97, sqrt(depth));
	}
	if (clear == 1.) {
		// The clearer water and ice are, the more of the sky they reflect. CoarseCells has the same colours for afar.
		// Coloured glass does so less, or it would look faded
		shown += SKY * (1. - colour.a) * (1. - .75 * glass);
	}
	result = vec4(fog(shown), colour.a);
}`,
});

/** Most pieces have one biome. They have a program of their own, as even asking whether there are more takes time. */
export const BLOCKS = blocks(`
vec3 tintOf(int painted) {
	return tints[painted];
}
`);

/** For pieces in which biomes run into each other. */
export const MIXED_BLOCKS = blocks(`${UNBEND}
uniform sampler2DArray biomes;   // colours of grass, leaves and water
uniform mat3 across;   // turns a direction in the picture into one in the world
uniform float texel;   // how much of them a block is wide
uniform vec2 eyeOver;   // where on them the eye is

vec3 tintOf(int painted) {
	if (painted < 1 || painted > 3) return tints[painted];
	// Few pixels need the place, so the corners need not hand it over
	vec3 place = across * vec3(gl_FragCoord.xy * lookAt.xy + lookAt.zw, 1) / gl_FragCoord.w;
	return textureLod(biomes, vec3(unbend(place) * texel + eyeOver, painted - 1), 0.).rgb;
}
`);

/** Cells of 2 or 4 blocks, each in one colour. The highest ones wear a picture on top. */
export const CELLS = {
	vertex: START + FACE + `
uniform float cell;
out vec2 inPiece;
out float open;
flat out uint kind;   // from the lowest bit: colour 15, side 3, light of the sky 3, whether it wears the picture 1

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
	inPiece = vec2(from.xz) + corner.xz - inward;
	gl_Position = matrix * vec4(bend((vec3(from) + corner) * cell + at), 1);
	open = float(face.x >> uint(24 + 2 * (gl_VertexID & 3)) & 3u) / 3.;
	kind = face.y & 32767u | uint(side) << 15 | (face.y >> 26 & 7u) << 18 | (face.y >> 15 & 1u) << 21;
}`,
	fragment: FRAGMENT_START + FADE + GONE + LIGHT + `
uniform sampler2D skin;
uniform vec3 part;   // which part of the picture belongs to the piece: its size per cell, and where it begins
in vec2 inPiece;
in float open;
flat in uint kind;

void main() {
	float g = grain();
	vec4 worn = texture(skin, inPiece * part.x + part.yz);
	if (g >= amount || g < goneAt(inPiece)) discard;
	vec3 own = vec3(kind >> 10 & 31u, kind >> 5 & 31u, kind & 31u) / 31.;
	if ((kind >> 21 & 1u) == 1u) {
		// A cell can reach over the edge of the map, where the picture has nothing
		if (worn.a < .05) discard;
		own = worn.rgb / worn.a;
	}
	int side = int(kind >> 15 & 7u);
	float sky = float(kind >> 18 & 7u) / 6.;
	bool isLikeTop = (kind >> 18 & 7u) == 7u;
	vec3 light = isLikeTop ? lightOf(3, 1., 1.) : lightOf(side, open, sky);
	result = vec4(fog(own * light), 1);
}`,
};

/** The land from far away: tops and walls of columns. The tops wear a picture, once it is here. */
export const COLUMNS = {
	vertex: START + FACE + GONE + `
uniform float cell;
flat out uint kind;   // from the lowest bit: colour 16, side 3, higher neighbours of a top 3, how much finer pieces show 7
out vec2 inPiece;

void main() {
	uvec2 face = readFace();
	int side = int(face.x >> 21 & 7u);
	vec2 s = vec2(gl_VertexID & 1, gl_VertexID >> 1 & 1);
	float down = (s.y - 1.) * float(face.y >> 16 & 511u);
	vec3 top = vec3(face.x & 63u, 0, face.x >> 6 & 63u) * cell + vec3(0, float(face.x >> 12 & 511u), 0);
	vec3 corner;
	if (side == 3) corner = vec3(s.x, 0, 1. - s.y) * cell;
	else if (side == 2) corner = vec3(s.x, 0, s.y) * cell;
	else if (side == 0) corner = vec3(0, down, s.x * cell);
	else if (side == 1) corner = vec3(cell, down, (1. - s.x) * cell);
	else if (side == 4) corner = vec3((1. - s.x) * cell, down, 0);
	else corner = vec3(s.x * cell, down, cell);

	inPiece = top.xz / cell + corner.xz / cell;
	float goneHere = goneAt(vec2(face.x & 63u, face.x >> 6 & 63u));
	gl_Position = goneHere == 1. ? vec4(0, 0, 2, 1) : matrix * vec4(bend(top + corner + at), 1);
	kind = face.y & 65535u | uint(side) << 16 | (face.y >> 25 & 7u) << 19 | uint(goneHere * 127. + .5) << 22;
}`,
	fragment: FRAGMENT_START + FADE + LIGHT + WATERY + `
uniform sampler2D skin;
uniform vec3 part;
uniform float worn;   // how much of the picture shows: it fades in
flat in uint kind;
in vec2 inPiece;

void main() {
	float g = grain();
	uint side = kind >> 16 & 7u;
	// All pixels of a face take the same way here, so the chip still knows which of the smaller copies to use
	vec4 picture = side == 3u && worn > 0. ? texture(skin, inPiece * part.x + part.yz) : vec4(0);
	if (g >= amount || g < float(kind >> 22) / 127.) discard;
	vec3 bright = lightOf(3, 1., 1.);
	if (worn == 1. && picture.a > .05) {
		// It has shade of its own
		result = vec4(fog(picture.rgb / picture.a * bright), 1);
		return;
	}
	vec3 own = vec3(kind >> 11 & 31u, kind >> 5 & 63u, kind & 31u) / vec3(31, 63, 31);
	float higher = float(kind >> 19 & 7u);
	vec3 light = side == 3u ? lightFrom(1., 1. - higher / 16., 1. - higher / 12.)
		: vec3(side == 0u ? .6 : side == 1u ? .72 : side == 5u ? .82 : .66);
	vec3 shown = own * mix(light, bright, watery(own));
	if (picture.a > .05) shown = mix(shown, picture.rgb / picture.a * bright, worn);
	result = vec4(fog(shown), 1);
}`,
};

/** The open sea around the map, or, behind everything else, inside it. */
export const SEA = {
	vertex: START + `
uniform bool isBehind;
out vec3 place;

void main() {
	vec2 s = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1.;
	place = vec3(s.x * 60000., at.y, -s.y * 60000.);
	gl_Position = matrix * vec4(place, 1);
	if (isBehind) gl_Position.z = gl_Position.w * .999999;
}`,
	fragment: FRAGMENT_START + LIGHT + `
uniform vec2 middle;
uniform vec3 water;
uniform float land;
uniform vec2 half_;   // of a map with corners
uniform bool isBehind;
in vec3 place;

void main() {
	vec2 away = abs(place.xz - middle);
	bool isInside = half_.x > 0. ? all(lessThan(away, half_ - 20.)) : length(away) < land;
	if (isInside != isBehind) discard;
	// All the way, or its far end would be a line across the sky
	result = vec4(fog(water * lightOf(3, 1., 1.), 1.), 1);
}`,
};

/** The sea of the ball and the sky around it, for each pixel on its own, so that its edge is smooth. Later its shade. */
export const BALL = {
	vertex: `#version 300 es
void main() {
	gl_Position = vec4(vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1., 0, 1);
}`,
	fragment: FRAGMENT_START + LIGHT + `
uniform mat4 matrix;
uniform mat3 turn;    // from the picture into the world
uniform vec3 centre;
uniform float curve;
uniform vec3 space;
uniform vec3 water;
uniform float below;   // the sea lies so much farther away than it looks, as large flat faces dip into the ball
uniform float shade;  // 0 for sea and sky, and otherwise how dark the edge of the ball gets
uniform mat3 roll;
uniform vec3 patches; // how solid those at the poles are, and between which angles from the equator they begin
uniform vec3 north;
uniform vec3 south;

const vec3 AIR = vec3(.42, .66, .88), NIGHT = vec3(.02, .05, .12);

void main() {
	vec3 ray = normalize(turn * vec3(gl_FragCoord.xy * lookAt.xy + lookAt.zw, -1));
	float radius = 1. / curve, along = dot(ray, centre), past = length(centre - ray * along);
	float edge = radius - past, covered = along > 0. ? clamp(edge / (along * lookAt.x) + .5, 0., 1.) : 0.;
	vec3 place = ray * (along - sqrt(max(0., edge * (radius + past))));
	if (shade > 0.) {
		gl_FragDepth = 1.;
		vec3 up = normalize(place - centre);
		float away = 1. - clamp(dot(up, -ray), 0., 1.), dark = along > 0. ? shade * away * away : 0.;
		vec3 night = mix(NIGHT, AIR, pow(away, 8.) * .5);
		result = vec4(night, dark);
		if (patches.x > 0.) {
			// Below the shade lies the patch
			float toSouth = dot(up, roll[2]), hides = patches.x * covered * smoothstep(patches.y, patches.z, asin(min(1., abs(toSouth))));
			float both = 1. - (1. - hides) * (1. - dark);
			result = vec4(((toSouth < 0. ? north : south) * daylight * hides * (1. - dark) + night * dark) / max(both, .001), both);
		}
		return;
	}
	vec3 sky = mix(space, AIR, .42 * exp(min(edge, 0.) * curve * 40.) * step(0., along));
	// The same haze as in fog(), or one would see where the sea of the map ends
	vec3 sea = mix(water * lightOf(3, 1., 1.) * daylight, skyColour, clamp((length(place) - fogFrom) / fogFrom, 0., 1.));
	result = vec4(mix(sky, sea, covered), 1);
	vec4 at = matrix * vec4(place + ray * below, 1);
	gl_FragDepth = covered > 0. ? clamp(at.z / at.w * .5 + .5, 0., 1.) : 1.;
}`,
};

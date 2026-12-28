// What the graphics chip does with markers. Places are counted from the middle of the world.
import { BEND } from './shaders.js';

const START = `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform vec3 at;       // the middle of the world, relative to the eye
uniform float lens;    // turns distances from the eye into those people think in, also when seen from straight above
uniform float pull;    // how far markers stand before walls and roofs they touch, for each block of distance
uniform vec2 picture;  // its size in pixels
${BEND}
uniform float around;  // so many blocks lead once around a planet, or 0

/** Where a place is, on that side of a planet that is nearer to the eye. All corners of one thing give the same key. */
vec3 put(vec3 place, vec3 key) {
	place += at;
	if (around > 0.) place.x -= round((key.x + at.x) / around) * around;
	return bend(place);
}
/** How well a place on the ball can be seen, as in globe.js. */
float visibility(vec3 place) {
	return curve == 0. ? 1. : smoothstep(.03, .2, dot(normalize(place - centre), normalize(-place)));
}
`;

const REACH = `
layout(location = 5) in vec4 reach;    // the ball around the marker: middle and radius
layout(location = 6) in vec2 limits;   // the nearest and farthest it is shown from

bool isShown() {
	float far = max(0., length(put(reach.xyz, reach.xyz)) - reach.w) * lens;
	return far >= limits.x && far <= limits.y;
}
`;

const NOWHERE = 'gl_Position = vec4(0, 0, 2, 1);';

export const FILLS = {
	vertex: START + REACH + `
layout(location = 0) in vec3 place;
layout(location = 1) in vec4 colour;
out vec4 shade;

void main() {
	shade = vec4(colour.rgb, colour.a * visibility(put(place, reach.xyz)));
	gl_Position = matrix * vec4(put(place, reach.xyz), 1);
	gl_Position.z += matrix[3].z * pull;
	if (!isShown()) ${NOWHERE}
}`,
	fragment: `#version 300 es
precision highp float;
in vec4 shade;
out vec4 result;

void main() {
	result = shade;
}`,
};

export const LINES = {
	vertex: START + REACH + `
layout(location = 0) in vec3 from;
layout(location = 1) in vec3 to;
layout(location = 2) in vec4 colour;
layout(location = 3) in float width;
uniform float density;   // pixels for each point of the screen
uniform float wider;
uniform float scale;     // pixels for a block at a distance of one block
uniform float strength;
uniform float looksAt;   // how far away that is what one looks at
flat out vec2 start;
flat out vec2 end;
flat out float half_;
flat out float large;    // whether it is much larger than what one looks at, as the border of the world mostly is
flat out vec4 shade;

const float NEAR = .3;

void main() {
	vec3 first = put(from, (from + to) / 2.), last = put(to, (from + to) / 2.);
	vec4 a = matrix * vec4(first, 1), b = matrix * vec4(last, 1);
	if (!isShown() || a.w < NEAR && b.w < NEAR) {
		${NOWHERE}
		return;
	}
	if (a.w < NEAR) a = mix(a, b, (NEAR - a.w) / (b.w - a.w));
	if (b.w < NEAR) b = mix(b, a, (NEAR - b.w) / (a.w - b.w));
	start = (a.xy / a.w * .5 + .5) * picture;
	end = (b.xy / b.w * .5 + .5) * picture;
	// Small areas far away would be all outline
	float middle = max(NEAR, (matrix * vec4(put(reach.xyz, reach.xyz), 1)).w);
	float most = max(1., reach.w * scale / middle * .3);
	half_ = (min(width * density, most) + wider * density) / 2.;
	large = smoothstep(.5, 1.5, reach.w / looksAt);
	shade = vec4(colour.rgb, strength * visibility((first + last) / 2.));

	vec2 along = end - start;
	along = length(along) > .001 ? normalize(along) : vec2(1, 0);
	vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1.;
	vec4 near = corner.x < 0. ? a : b;
	vec2 shift = (along * corner.x + vec2(-along.y, along.x) * corner.y) * (half_ + 1.);
	gl_Position = near;
	gl_Position.xy += shift / picture * 2. * near.w;
	gl_Position.z += matrix[3].z * pull;
}`,
	fragment: `#version 300 es
precision highp float;
flat in vec2 start;
flat in vec2 end;
flat in float half_;
flat in float large;
flat in vec4 shade;
uniform float lens;
uniform float looksAt;
uniform float until;   // from how far away on it fades, and at twice that it is gone
out vec4 result;

void main() {
	vec2 along = end - start, here = gl_FragCoord.xy - start;
	float share = clamp(dot(here, along) / max(dot(along, along), 1e-6), 0., 1.);
	float far = lens / gl_FragCoord.w;
	// Otherwise it would be a thick line across the whole horizon
	float rest = 1. - large * smoothstep(1., 3., far / looksAt);
	float cover = clamp(max(half_ * mix(.4, 1., rest), .5) + .5 - length(here - along * share), 0., 1.) * mix(.25, 1., rest);
	if (cover == 0.) discard;
	result = vec4(shade.rgb, shade.a * cover * (1. - smoothstep(until, until * 2., far)));
}`,
};

/** Pictures and labels of points. They always face the eye, and stand as far away as their point. */
export const SIGNS = {
	vertex: START + `
layout(location = 0) in vec3 point;
layout(location = 1) in vec4 box;     // its left lower corner from the point, and its size, in pixels
layout(location = 2) in vec4 from;    // the same in the sheet, from the top
layout(location = 3) in float visible;
uniform highp sampler2D sheet;
out vec2 uv;
flat out float alpha;

void main() {
	vec2 corner = vec2(gl_VertexID & 1, gl_VertexID >> 1);
	uv = (from.xy + vec2(corner.x, 1. - corner.y) * from.zw) / vec2(textureSize(sheet, 0));
	alpha = visible;
	gl_Position = matrix * vec4(put(point, point), 1);
	// On whole pixels, so that text is sharp
	vec2 pixel = round((gl_Position.xy / gl_Position.w * .5 + .5) * picture) + box.xy + corner * box.zw;
	gl_Position.xy = (pixel / picture * 2. - 1.) * gl_Position.w;
}`,
	fragment: `#version 300 es
precision highp float;
uniform highp sampler2D sheet;
in vec2 uv;
flat in float alpha;
out vec4 result;

void main() {
	result = texture(sheet, uv) * alpha;
	if (result.a == 0.) discard;
}`,
};

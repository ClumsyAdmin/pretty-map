// Draws players into the picture of the city, so that they stand behind walls and trees. figures.js loads this once
// somebody is near enough.
import { makeProgramAside } from '../graphics.js';
import { LOOKS } from '../worlds.js';
import { CORNER, HEIGHT, makeModel } from './figure-model.js';
import { Skins } from './skins.js';

/** Textures 0 to 4 belong to the city. */
const SKIN_UNIT = 5, CITY_UNIT = 6;
/** A player's shadow is this many dots wide to each side. */
const SHADOW = 11;
/** The spot in the middle of the head that has to be seen: how high, how large, and how far before the middle, in dots. */
const HEAD = 28, SPOT = 1.5, BEFORE = 9;
const NOBODY = [1, 1, 1], FOLLOWED = [.11, .49, .84];
const PARTS = [[0, 3, 0], [1, 3, 3], [2, 3, 6], [3, 2, 9], [4, 1, 11]];

// The city is only a picture when players move and it does not, so then its depth comes from a texture
const HIDE = `
uniform highp sampler2D city;
uniform bool hasCity;

void hide() {
	if (hasCity && gl_FragCoord.z > texelFetch(city, ivec2(gl_FragCoord.xy), 0).r) discard;
}
`;

const FIGURE = {
	vertex: `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform vec3 at;       // the feet, relative to the eye
uniform vec3 pose;     // the sine and cosine of the way they look, and how far the legs are apart
uniform float dot_;    // the size of a dot of the skin in blocks
uniform float more;    // how many dots the edge stands off
layout(location = 0) in vec3 place;
layout(location = 1) in vec3 outward;
layout(location = 2) in vec3 normal;
layout(location = 3) in vec2 inSkin;
layout(location = 4) in float part;
out vec2 uv;
out float light;

vec3 turned(vec3 v) {
	return vec3(v.x * pose.y + v.z * pose.x, v.y, v.z * pose.y - v.x * pose.x);
}

void main() {
	int i = int(part);
	float swing = pose.z * (i == 1 ? .8 : i == 2 ? -.8 : i == 3 ? -1. : i == 4 ? 1. : 0.);
	float joint = i < 3 ? 22. : 12., s = sin(swing), c = cos(swing);
	mat3 bend = mat3(1, 0, 0, 0, c, s, 0, -s, c);
	vec3 p = bend * (place + outward * more - vec3(0, joint, 0)) + vec3(0, joint, 0);
	// Arms hang a little away from the body
	if (i == 1 || i == 2) p.x += (i == 1 ? -.05 : .05) * (joint - p.y);
	gl_Position = matrix * vec4(turned(p) * dot_ + at, 1);
	vec3 n = turned(bend * normal);
	// As shaders.js lights the sides of blocks
	light = dot(n * n, vec3(n.x < 0. ? .66 : .78, n.y < 0. ? .55 : 1., n.z < 0. ? .72 : .9));
	uv = inSkin;
}`,
	fragment: `#version 300 es
precision highp float;
uniform sampler2D skin;
uniform vec3 daylight;
uniform vec4 edge;     // its colour, and whether this is the edge
in vec2 uv;
in float light;
out vec4 result;
${HIDE}
void main() {
	hide();
	vec4 colour = texture(skin, uv);
	if (edge.a == 0. && colour.a < .5) discard;
	result = vec4(edge.a == 0. ? colour.rgb * light * daylight : edge.rgb, 1);
}`,
};

const FLAT = {
	vertex: `#version 300 es
precision highp float;
uniform mat4 matrix;
uniform vec3 at;
uniform vec3 right;
uniform vec3 up;
out vec2 place;

void main() {
	place = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2. - 1.;
	gl_Position = matrix * vec4(at + right * place.x + up * place.y, 1);
	gl_Position.z -= gl_Position.w * 2e-5;
}`,
	fragment: `#version 300 es
precision highp float;
in vec2 place;
out vec4 result;
${HIDE}
void main() {
	hide();
	result = vec4(0, 0, 0, .42 * (1. - smoothstep(.25, 1., length(place))));
}`,
};

export async function makeFigurePainter(gl) {
	return new FigurePainter(gl, ...await Promise.all([FIGURE, FLAT].map(source => makeProgramAside(gl, source))));
}

class FigurePainter {
	#gl;
	#figure;
	#flat;
	#models;
	#skins;
	/** For the shapes that need no numbers. */
	#nothing;

	constructor(gl, figure, flat) {
		this.#gl = gl;
		this.#figure = figure;
		this.#flat = flat;
		this.#skins = new Skins(gl, SKIN_UNIT);
		this.#nothing = gl.createVertexArray();
		this.#models = [false, true].map(isSlim => this.#model(makeModel(isSlim)));
	}

	#model(numbers) {
		const gl = this.#gl, layout = gl.createVertexArray();
		gl.bindVertexArray(layout);
		gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer());
		gl.bufferData(gl.ARRAY_BUFFER, numbers, gl.STATIC_DRAW);
		for (const [location, count, offset] of PARTS) {
			gl.enableVertexAttribArray(location);
			gl.vertexAttribPointer(location, count, gl.FLOAT, false, CORNER * 4, offset * 4);
		}
		gl.bindVertexArray(null);
		return { layout, count: numbers.length / CORNER };
	}

	/**
	 * @param figures the farthest first
	 * @param depth   how far away the city is, or null while it is still on the film
	 */
	draw(figures, camera, depth) {
		if (!figures.length) return;
		const gl = this.#gl, { eye } = camera;
		const feet = figures.map(({ at }) => at.map((value, i) => value - eye[i]));
		gl.enable(gl.DEPTH_TEST);
		gl.depthFunc(gl.LEQUAL);
		gl.disable(gl.CULL_FACE);
		gl.activeTexture(gl.TEXTURE0 + CITY_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, depth);
		this.#drawBodies(figures, feet, this.#use(this.#figure, camera, depth));
		const at = this.#use(this.#flat, camera, depth);
		gl.bindVertexArray(this.#nothing);
		gl.depthMask(false);
		this.#drawShadows(figures, feet, at);
		this.#look(figures, feet, at, camera.matrix);
		gl.depthMask(true);
		gl.enable(gl.CULL_FACE);
		gl.bindVertexArray(null);
		gl.bindTexture(gl.TEXTURE_2D, null);
	}

	#use({ program, at }, camera, depth) {
		const gl = this.#gl;
		gl.useProgram(program);
		gl.uniformMatrix4fv(at.matrix, false, new Float32Array(camera.matrix));
		gl.uniform1i(at.city, CITY_UNIT);
		gl.uniform1i(at.hasCity, depth ? 1 : 0);
		return at;
	}

	#drawBodies(figures, feet, at) {
		const gl = this.#gl;
		gl.disable(gl.BLEND);
		gl.uniform1i(at.skin, SKIN_UNIT);
		gl.uniform3fv(at.daylight, LOOKS[view.about.kind].light);
		figures.forEach((figure, i) => {
			const { texture, isSlim } = this.#skins.of(figure.player.face), { layout, count } = this.#models[+isSlim];
			gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
			gl.bindTexture(gl.TEXTURE_2D, texture);
			gl.bindVertexArray(layout);
			gl.uniform3fv(at.at, feet[i]);
			gl.uniform3f(at.pose, Math.sin(figure.turn), Math.cos(figure.turn), figure.swing);
			gl.uniform1f(at.dot_, figure.height / HEIGHT);
			if (figure.edge > 0) {
				// Does not count as something that hides, or it would cover its own player
				gl.depthMask(false);
				gl.uniform1f(at.more, figure.edge * HEIGHT / figure.tall);
				gl.uniform4f(at.edge, ...figure.isFollowed ? FOLLOWED : NOBODY, 1);
				gl.drawArrays(gl.TRIANGLES, 0, count);
				gl.depthMask(true);
			}
			gl.uniform1f(at.more, 0);
			gl.uniform4f(at.edge, 0, 0, 0, 0);
			gl.drawArrays(gl.TRIANGLES, 0, count);
		});
	}

	#drawShadows(figures, feet, at) {
		const gl = this.#gl;
		gl.enable(gl.BLEND);
		gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ZERO, gl.ONE);
		figures.forEach(({ height }, i) => {
			const size = SHADOW * height / HEIGHT, [x, y, z] = feet[i];
			gl.uniform3f(at.at, x, y + .02, z);
			gl.uniform3f(at.right, size, 0, 0);
			gl.uniform3f(at.up, 0, 0, size);
			gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
		});
		gl.disable(gl.BLEND);
	}

	/** Asks the graphics chip whether the middle of each head can be seen. The answer comes later, see `answer`. */
	#look(figures, feet, at, m) {
		const gl = this.#gl;
		const [right, up, ahead] = [0, 1, 3].map(row => {
			const axis = [m[row], m[4 + row], m[8 + row]], length = Math.hypot(...axis);
			return axis.map(value => value / length);
		});
		gl.colorMask(false, false, false, false);
		figures.forEach((figure, i) => {
			if (figure.question) return;
			const dot = figure.height / HEIGHT;
			gl.uniform3fv(at.at, feet[i].map((value, axis) => value - ahead[axis] * BEFORE * dot + (axis === 1 ? HEAD * dot : 0)));
			gl.uniform3fv(at.right, right.map(value => value * SPOT * dot));
			gl.uniform3fv(at.up, up.map(value => value * SPOT * dot));
			figure.question = gl.createQuery();
			gl.beginQuery(gl.ANY_SAMPLES_PASSED, figure.question);
			gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
			gl.endQuery(gl.ANY_SAMPLES_PASSED);
		});
		gl.colorMask(true, true, true, false);
	}

	/** Whether the head of this one was seen in a picture before, or undefined while nobody knows. */
	answer(figure) {
		const gl = this.#gl, { question } = figure;
		if (!question || !gl.getQueryParameter(question, gl.QUERY_RESULT_AVAILABLE)) return undefined;
		const isSeen = !!gl.getQueryParameter(question, gl.QUERY_RESULT);
		this.forget(figure);
		return isSeen;
	}

	forget(figure) {
		this.#gl.deleteQuery(figure.question);
		figure.question = null;
	}
}

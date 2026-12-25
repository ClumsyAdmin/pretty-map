// Draws the chosen pieces.
import { loadTextures, makeProgram } from './graphics.js';
import { BLOCKS as BLOCK_SHADERS, CELLS, COLUMNS, SEA } from './shaders.js';
import { BLOCKS, LAST_CELLS, widthOf } from './pieces.js';
import { LOOKS } from './worlds.js';

/** Rooms and small parts are left out beyond these distances, in blocks. */
const ROOMS_UNTIL = 150, SMALL_UNTIL = 220;
const BYTES_PER_FACE = 8;

export class Painter {
	#gl;
	#city;
	#blocks;
	#cells;
	#columns;
	#sea;
	#textures = [];
	/** Faces in the last picture. */
	faces = 0;
	/** For measuring: 'near' or 'far' draws only those pieces, and `all` also what lies outside the picture. */
	only = null;
	all = false;

	constructor(gl, city) {
		this.#gl = gl;
		this.#city = city;
		this.#blocks = makeProgram(gl, BLOCK_SHADERS);
		this.#cells = makeProgram(gl, CELLS);
		this.#columns = makeProgram(gl, COLUMNS);
		this.#sea = makeProgram(gl, SEA);
		this.showShapes();
	}

	showShapes() {
		for (const texture of this.#textures) this.#gl.deleteTexture(texture);
		this.#textures = loadTextures(this.#gl, this.#city.shapes, this.#city.textures);
	}

	draw(items, camera) {
		const gl = this.#gl;
		gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
		gl.clearColor(...this.#look.sky, 1);
		gl.disable(gl.BLEND);
		gl.depthMask(true);
		gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
		gl.enable(gl.DEPTH_TEST);
		gl.enable(gl.CULL_FACE);
		gl.depthFunc(gl.LEQUAL);
		this.faces = 0;
		// Near ones first: what they cover need not be painted
		const seen = items.filter(item => this.#isInPicture(item.piece, camera)).sort((a, b) => a.distance - b.distance);
		const blocks = seen.filter(({ piece }) => piece.level === BLOCKS);
		if (this.only !== 'far') this.#drawBlocks(blocks, camera);
		if (this.only !== 'near') this.#drawCells(seen, camera);
		this.#drawColumns(seen, camera);
		if (this.#city.about.kind === 'land') this.#drawSea(camera);
		this.#drawClear(blocks.reverse(), camera);
		return blocks.length;
	}

	get #look() {
		return LOOKS[this.#city.about.kind];
	}

	/** A loaded piece knows how high it really is: leaves it out when that box is outside the picture. */
	#isInPicture(piece, camera) {
		if (this.all || piece.level > LAST_CELLS || piece.height === undefined) return true;
		const width = widthOf(piece.level), cell = width / 64, { eye } = camera;
		return camera.sees(piece.x * width - eye[0] - 2, piece.lowest * cell - eye[1] - 2, piece.z * width - eye[2] - 2,
			width + 4, piece.height * cell + 4);
	}

	#use({ program, at }, camera) {
		const gl = this.#gl;
		gl.useProgram(program);
		gl.uniformMatrix4fv(at.matrix, false, new Float32Array(camera.matrix));
		gl.uniform1f(at.fogFrom, Math.max(2600, camera.reach * 1.7));
		gl.uniform3fv(at.skyColour, this.#look.sky);
		gl.uniform3fv(at.daylight, this.#look.light);
		return at;
	}

	#drawBlocks(items, camera) {
		const gl = this.#gl, at = this.#use(this.#blocks, camera);
		gl.uniform1i(at.quads, 0);
		gl.uniform1i(at.pictures, 1);
		gl.uniform3fv(at['tints[0]'], this.#city.shapes.tints.flat());
		gl.uniform1f(at.lens, camera.d / camera.reach);
		gl.uniform1f(at.clear, 0);
		gl.enable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		for (const { piece, distance, fade } of items) {
			if (!piece.solid) continue;
			gl.uniform1f(at.fade, fade);
			// The faces lie in groups: outside, small parts, rooms. Each has the six sides and the slanted ones
			const groups = distance < ROOMS_UNTIL ? 3 : distance < SMALL_UNTIL ? 2 : 1;
			this.#drawSides(piece, groups * 7, 7, at, camera);
		}
		gl.disable(gl.SAMPLE_ALPHA_TO_COVERAGE);
	}

	#drawCells(items, camera) {
		const gl = this.#gl, at = this.#use(this.#cells, camera);
		for (const { piece, skip, fade } of items) {
			if (piece.level === BLOCKS || piece.level > LAST_CELLS || !piece.solid) continue;
			gl.uniform1ui(at.skip, skip);
			gl.uniform1f(at.fade, fade);
			gl.uniform1f(at.cell, 2 ** piece.level);
			this.#drawSides(piece, 6, 6, at, camera);
		}
	}

	#drawColumns(items, camera) {
		const gl = this.#gl, at = this.#use(this.#columns, camera);
		for (const { piece, skip, fade } of items) {
			if (piece.level <= LAST_CELLS || !piece.solid) continue;
			gl.uniform1ui(at.skip, skip);
			gl.uniform1f(at.fade, fade);
			gl.uniform1f(at.cell, 2 ** piece.level);
			this.#drawAll(piece, piece.solid, at, camera);
		}
	}

	#drawSea(camera) {
		const gl = this.#gl, at = this.#use(this.#sea, camera), { sea, middle, radius } = this.#city.about;
		gl.uniform3f(at.at, 0, sea + 61 - camera.eye[1], 0);
		gl.uniform2f(at.middle, middle[0] - camera.eye[0], middle[1] - camera.eye[2]);
		gl.uniform1f(at.land, radius - 20);
		gl.bindVertexArray(null);
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
	}

	/** Glass and water, from far to near. */
	#drawClear(items, camera) {
		const gl = this.#gl;
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		const at = this.#use(this.#blocks, camera);
		gl.uniform1f(at.clear, 1);
		for (const { piece, fade } of items) {
			if (!piece.clear) continue;
			gl.uniform1f(at.fade, fade);
			this.#drawAll(piece, piece.clear, at, camera);
		}
		gl.depthMask(true);
	}

	#drawAll(piece, list, at, { eye }) {
		const gl = this.#gl, width = widthOf(piece.level);
		gl.uniform3f(at.at, piece.x * width - eye[0], -eye[1], piece.z * width - eye[2]);
		gl.bindVertexArray(list.layout);
		gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, list.count);
		this.faces += list.count;
	}

	/** Leaves out the sides that face away from the eye, and draws the rest in as few calls as possible. */
	#drawSides(piece, count, sides, at, { eye }) {
		const gl = this.#gl, width = widthOf(piece.level), cell = width / 64;
		const x = piece.x * width - eye[0], z = piece.z * width - eye[2], bottom = piece.lowest * cell - eye[1];
		const canBeSeen = [x + width > 0, x < 0, bottom + piece.height * cell > 0, bottom < 0, z + width > 0, z < 0, true];
		gl.uniform3f(at.at, x, -eye[1], z);
		gl.bindVertexArray(piece.solid.layout);
		gl.bindBuffer(gl.ARRAY_BUFFER, piece.solid.buffer);
		let from = 0, faces = 0, next = 0;
		const flush = () => {
			if (faces) {
				gl.vertexAttribIPointer(0, 2, gl.UNSIGNED_INT, 0, from * BYTES_PER_FACE);
				gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, faces);
				this.faces += faces;
			}
			faces = 0;
		};
		for (let i = 0; i < count; i++) {
			if (canBeSeen[i % sides]) {
				if (!faces) from = next;
				faces += piece.parts[i];
			} else {
				flush();
			}
			next += piece.parts[i];
		}
		flush();
	}
}

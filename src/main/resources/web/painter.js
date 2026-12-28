// Draws the chosen pieces.
import { BIOMES_UNIT, drawFaces, FACES_UNIT, loadTextures, makeCorners, SKIN_UNIT, startPrograms } from './graphics.js';
import { BLOCKS, LAST_CELLS, PROPS, widthOf } from './levels.js';
import { BIOMES_WIDE } from './piece.js';
import { touch } from './redraw.js';
import { BLOCKS as BLOCK_SHADERS, CELLS, COLUMNS, SEA } from './shaders.js';
import { Waters } from './waters.js';
import { LOOKS } from './worlds.js';

/** Rooms and small parts are left out beyond these distances, in blocks. */
const ROOMS_UNTIL = 150, SMALL_UNTIL = 220;

const TRY_AGAIN = 5000;
/** So many blocks wide is the place of one biome. */
const BIOME = 4;

/** Long before the first picture: these take the graphics chip a while. */
export const startPainter = gl => startPrograms(gl, BLOCK_SHADERS, CELLS, COLUMNS, SEA);

export class Painter {
	#gl;
	#city;
	#blocks;
	#cells;
	#columns;
	#sea;
	#corners;
	#textures = [];
	#tints;
	#waters = new Waters();
	/** How the usual biome paints blocks. A piece says nothing when that is its only one. */
	#usual;
	/** What the shaders know of that at the moment. */
	#shown;
	/** Draws furniture and the like, once there is any in the picture. */
	#props;
	/** Faces in the last picture. */
	faces = 0;
	/** For measuring: 'near' or 'far' draws only those pieces, and `all` also what lies outside the picture. */
	only = null;
	all = false;

	/** `programs` is what `startPainter` returned. */
	constructor(gl, city, programs) {
		this.#gl = gl;
		this.#city = city;
		[this.#blocks, this.#cells, this.#columns, this.#sea] = programs();
		this.#corners = makeCorners(gl);
	}

	/** Real blocks are drawn from here on. */
	showShapes(table, tints, pictures) {
		for (const texture of this.#textures) this.#gl.deleteTexture(texture);
		this.#textures = loadTextures(this.#gl, table, pictures);
		this.#tints = tints.flat();
		this.#usual = this.#tints.slice(3, 12);
	}

	draw(items, camera) {
		const gl = this.#gl;
		gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
		gl.clearColor(...this.#look.sky, 1);
		gl.disable(gl.BLEND);
		gl.depthMask(true);
		gl.colorMask(true, true, true, true);
		gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
		// Leaves and glass are half clear to what is drawn behind them, but the picture is not to the page behind it:
		// that would shine through at every edge
		gl.colorMask(true, true, true, false);
		gl.enable(gl.DEPTH_TEST);
		gl.enable(gl.CULL_FACE);
		gl.depthFunc(gl.LEQUAL);
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
		gl.bindVertexArray(this.#corners);
		this.faces = 0;
		// Near ones first: what they cover need not be painted
		const seen = items.filter(item => this.#isInPicture(item.piece, camera)).sort((a, b) => a.distance - b.distance);
		const blocks = seen.filter(({ piece }) => piece.level === BLOCKS);
		this.#meetWaters(blocks);
		if (this.only !== 'far') this.#drawBlocks(blocks, camera);
		if (this.only !== 'near') this.#drawCells(seen, camera);
		if (this.only !== 'far') this.#drawProps(blocks, camera);
		this.#drawColumns(seen, camera);
		if (this.#city.about.kind === 'land') this.#drawSea(camera);
		this.#drawClear(blocks.reverse(), camera);
		return blocks.length;
	}

	#meetWaters(blocks) {
		for (const { piece: { biomes } } of blocks) {
			if (!biomes || biomes.isMet) continue;
			biomes.isMet = true;
			for (let i = 6; i < biomes.colours.length; i += 9) this.#waters.meet([...biomes.colours.subarray(i, i + 3)]);
		}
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
		const { width, height } = gl.canvas, lens = 1 / camera.zoom;
		gl.uniform4f(at.lookAt, 2 / height * lens, 2 / height * lens, -width / height * lens, -lens);
		if (at.faces) gl.uniform1i(at.faces, FACES_UNIT);
		if (at.waters) gl.uniformMatrix4fv(at.waters, false, this.#waters.matrix);
		return at;
	}

	#drawBlocks(items, camera) {
		if (!this.#tints) return; // the shapes are still on their way
		const gl = this.#gl, at = this.#use(this.#blocks, camera);
		gl.uniform1i(at.quads, 0);
		gl.uniform1i(at.pictures, 1);
		gl.uniform1i(at.biomes, BIOMES_UNIT);
		this.#startBiomes(at, camera);
		gl.uniform3fv(at['tints[0]'], this.#tints);
		gl.uniform1f(at.lens, camera.d / camera.reach);
		gl.uniform1f(at.clear, 0);
		gl.enable(gl.SAMPLE_ALPHA_TO_COVERAGE);
		for (const { piece, distance, amount } of items) {
			if (!piece.solid) continue;
			gl.uniform1f(at.amount, amount);
			this.#showBiomes(piece, at, camera);
			// The faces lie in groups: outside, small parts, rooms. Each has the six sides and the slanted ones
			const groups = distance < ROOMS_UNTIL ? 3 : distance < SMALL_UNTIL ? 2 : 1;
			this.#drawSides(piece, groups * 7, 7, at, camera);
		}
		gl.disable(gl.SAMPLE_ALPHA_TO_COVERAGE);
	}

	/** Has to come before the pieces of a picture. */
	#startBiomes(at, { right, up, back }) {
		const texels = 1 / (BIOME * BIOMES_WIDE);
		this.#gl.uniformMatrix3x2fv(at.across, false, [right[0], right[2], up[0], up[2], -back[0], -back[2]].map(part => part * texels));
		this.#shown = undefined;
	}

	/** Says how grass, leaves and water look in a piece. Most have a single biome, and many of them the same. */
	#showBiomes({ x, z, biomes }, at, { eye }) {
		const gl = this.#gl, width = widthOf(BLOCKS);
		if (biomes === this.#shown) return;
		this.#shown = biomes;
		gl.uniform1i(at.isMixed, biomes?.texture ? 1 : 0);
		if (!biomes?.texture) {
			gl.uniform3fv(at['biome[0]'], biomes ? Array.from(biomes.colours, part => part / 255) : this.#usual);
			return;
		}
		const over = (eye, corner) => ((eye - corner * width) / BIOME + 1) / BIOMES_WIDE;
		gl.uniform2f(at.eyeOver, over(eye[0], x), over(eye[2], z));
		gl.activeTexture(gl.TEXTURE0 + BIOMES_UNIT);
		gl.bindTexture(gl.TEXTURE_2D_ARRAY, biomes.texture);
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	}

	#drawProps(items, camera) {
		if (this.#props === undefined) {
			if (items.some(({ piece }) => this.#city.has(PROPS, piece.x, piece.z))) this.#loadProps();
			return;
		}
		if (!this.#props) return;
		this.faces += this.#props.draw(items, camera, program => this.#use(program, camera));
		this.#gl.activeTexture(this.#gl.TEXTURE0 + FACES_UNIT);
		this.#gl.bindVertexArray(this.#corners);
	}

	async #loadProps() {
		this.#props = null;
		try {
			const { makeProps } = await import('./props.js');
			this.#props = await makeProps(this.#gl, this.#city);
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
			this.#props = undefined;
		}
		touch();
	}

	/** Files of furniture that are on their way. */
	get coming() {
		return this.#props === null ? 1 : this.#props?.coming ?? 0;
	}

	#drawCells(items, camera) {
		const gl = this.#gl, at = this.#use(this.#cells, camera);
		gl.uniform1i(at.skin, SKIN_UNIT);
		for (const { piece, amount, gone } of items) {
			if (piece.level === BLOCKS || piece.level > LAST_CELLS || !piece.solid) continue;
			this.#leaveOut(gone, at);
			gl.uniform1f(at.amount, amount);
			gl.uniform1f(at.cell, 2 ** piece.level);
			if (piece.skin) this.#dress(piece.skin, at);
			else if (piece.fine?.texture) this.#dress(piece.fine.texture, at);
			else if (piece.picture) this.#dress(piece.picture.texture, at, .5, piece.x & 1, piece.z & 1);
			this.#drawSides(piece, 6, 6, at, camera);
		}
	}

	/** Lets a piece wear a picture, or the part of it that is `size` of its width and lies at x, z. */
	#dress({ texture }, at, size = 1, x = 0, z = 0) {
		const gl = this.#gl;
		gl.uniform3f(at.part, size / 64, size * x, size * z);
		gl.activeTexture(gl.TEXTURE0 + SKIN_UNIT);
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.activeTexture(gl.TEXTURE0 + FACES_UNIT);
	}

	/** `gone` says how much of each square of the piece finer ones show instead. */
	#leaveOut(gone, at) {
		this.#gl.uniform1i(at.hasGone, gone ? 1 : 0);
		if (gone) this.#gl.uniform4fv(at['gone[0]'], gone);
	}

	#drawColumns(items, camera) {
		const gl = this.#gl, at = this.#use(this.#columns, camera);
		gl.uniform1i(at.skin, SKIN_UNIT);
		for (const { piece, amount, gone } of items) {
			if (piece.level <= LAST_CELLS || !piece.solid) continue;
			this.#leaveOut(gone, at);
			gl.uniform1f(at.amount, amount);
			gl.uniform1f(at.cell, 2 ** piece.level);
			const picture = piece.picture?.texture;
			gl.uniform1f(at.worn, picture ? piece.picture.shown : 0);
			if (picture) this.#dress(picture, at);
			this.#drawAll(piece, piece.solid, at, camera);
		}
	}

	#drawSea(camera) {
		const gl = this.#gl, at = this.#use(this.#sea, camera), { sea, middle, radius } = this.#city.about;
		gl.uniform3f(at.at, 0, sea + 61 - camera.eye[1], 0);
		gl.uniform2f(at.middle, middle[0] - camera.eye[0], middle[1] - camera.eye[2]);
		gl.uniform1f(at.land, radius - 20);
		gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
	}

	/** Glass and water, from far to near. */
	#drawClear(items, camera) {
		if (!this.#tints) return;
		const gl = this.#gl;
		gl.enable(gl.BLEND);
		gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
		gl.depthMask(false);
		const at = this.#use(this.#blocks, camera);
		gl.uniform1f(at.clear, 1);
		for (const { piece, amount } of items) {
			if (!piece.clear) continue;
			gl.uniform1f(at.amount, amount);
			this.#showBiomes(piece, at, camera);
			this.#drawAll(piece, piece.clear, at, camera);
		}
		gl.depthMask(true);
	}

	#drawAll(piece, list, at, { eye }) {
		const gl = this.#gl, width = widthOf(piece.level);
		gl.uniform3f(at.at, piece.x * width - eye[0], -eye[1], piece.z * width - eye[2]);
		gl.bindTexture(gl.TEXTURE_2D, list.texture);
		drawFaces(gl, at.first, 0, list.count);
		this.faces += list.count;
	}

	/** Leaves out the sides that face away from the eye, and draws the rest in as few calls as possible. */
	#drawSides(piece, count, sides, at, { eye }) {
		const gl = this.#gl, width = widthOf(piece.level), cell = width / 64;
		const x = piece.x * width - eye[0], z = piece.z * width - eye[2], bottom = piece.lowest * cell - eye[1];
		const canBeSeen = [x + width > 0, x < 0, bottom + piece.height * cell > 0, bottom < 0, z + width > 0, z < 0, true];
		gl.uniform3f(at.at, x, -eye[1], z);
		gl.bindTexture(gl.TEXTURE_2D, piece.solid.texture);
		let from = 0, faces = 0, next = 0;
		const flush = () => {
			if (faces) drawFaces(gl, at.first, from, faces);
			this.faces += faces;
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

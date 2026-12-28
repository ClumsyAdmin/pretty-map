// The skins of players on the graphics chip. They come from the map's own server, as faces do.
import { stir } from '../redraw.js';
import { plainSkin, SIZE } from './figure-model.js';
import { roster } from './roster.js';

/** With more than this, those that nobody on the map wears go. */
const KEPT = 100;
const TRY_AGAIN = 5000;
/** Skins with slim arms are clear here. Skin.java sees to that. */
const SLIM = (20 * SIZE + 54) * 4 + 3;

export class Skins {
	#gl;
	#unit;
	#plain;
	/** By the keys of faces. Those on their way look plain. */
	#skins = new Map();

	constructor(gl, unit) {
		this.#gl = gl;
		this.#unit = unit;
		this.#plain = this.#upload(plainSkin());
	}

	/** Returns { texture, isSlim }. */
	of(key) {
		if (!key) return this.#plain;
		if (!this.#skins.has(key)) {
			if (this.#skins.size >= KEPT) this.#letGo();
			this.#skins.set(key, this.#plain);
			this.#load(key);
		}
		return this.#skins.get(key);
	}

	async #load(key) {
		try {
			const picture = new Image();
			picture.src = `data/parts/players/${key}-skin.png`;
			await picture.decode();
			const canvas = document.createElement('canvas');
			canvas.width = canvas.height = SIZE;
			const brush = canvas.getContext('2d', { willReadFrequently: true });
			brush.drawImage(picture, 0, 0);
			if (!this.#skins.has(key)) return;
			this.#skins.set(key, this.#upload(brush.getImageData(0, 0, SIZE, SIZE)));
			stir();
		} catch {
			setTimeout(() => this.#skins.has(key) && this.#load(key), TRY_AGAIN);
		}
	}

	#upload(skin) {
		const gl = this.#gl, texture = gl.createTexture();
		gl.activeTexture(gl.TEXTURE0 + this.#unit);
		gl.bindTexture(gl.TEXTURE_2D, texture);
		gl.texStorage2D(gl.TEXTURE_2D, 1, gl.RGBA8, SIZE, SIZE);
		gl.texSubImage2D(gl.TEXTURE_2D, 0, 0, 0, SIZE, SIZE, gl.RGBA, gl.UNSIGNED_BYTE, skin.data);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
		gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
		return { texture, isSlim: skin.data[SLIM] === 0 };
	}

	#letGo() {
		const worn = new Set(roster.players.map(player => player.face));
		for (const [key, skin] of this.#skins) {
			if (worn.has(key)) continue;
			this.#skins.delete(key);
			if (skin !== this.#plain) this.#gl.deleteTexture(skin.texture);
		}
	}
}

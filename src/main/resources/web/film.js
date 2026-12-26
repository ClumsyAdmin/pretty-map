// What a picture is drawn on before the canvas shows it. A canvas can smooth edges by itself, but then the browser
// takes more memory for the depth of each point than it needs, and keeps it while nothing is drawn.

/** How many points make one pixel, so that edges are smooth. Every browser can do this many. */
const POINTS = 4;

export class Film {
	#gl;
	#frame = null;
	#buffers = [];
	#width = 0;
	#height = 0;

	constructor(gl) {
		this.#gl = gl;
	}

	/** From here on everything is drawn on the film. */
	begin() {
		const gl = this.#gl, { width, height } = gl.canvas;
		if (!this.#frame || width !== this.#width || height !== this.#height) this.#make(width, height);
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
	}

	#make(width, height) {
		const gl = this.#gl;
		this.#drop();
		this.#width = width;
		this.#height = height;
		this.#frame = gl.createFramebuffer();
		gl.bindFramebuffer(gl.FRAMEBUFFER, this.#frame);
		this.#attach(gl.RGBA8, gl.COLOR_ATTACHMENT0);
		this.#attach(gl.DEPTH_COMPONENT24, gl.DEPTH_ATTACHMENT);
	}

	#attach(format, place) {
		const gl = this.#gl, buffer = gl.createRenderbuffer();
		gl.bindRenderbuffer(gl.RENDERBUFFER, buffer);
		gl.renderbufferStorageMultisample(gl.RENDERBUFFER, POINTS, format, this.#width, this.#height);
		gl.framebufferRenderbuffer(gl.FRAMEBUFFER, place, gl.RENDERBUFFER, buffer);
		this.#buffers.push(buffer);
	}

	/** Puts the picture onto the canvas. The film need not remember anything after that. */
	end() {
		const gl = this.#gl, area = [0, 0, this.#width, this.#height];
		gl.bindFramebuffer(gl.DRAW_FRAMEBUFFER, null);
		gl.invalidateFramebuffer(gl.READ_FRAMEBUFFER, [gl.DEPTH_ATTACHMENT]);
		gl.blitFramebuffer(...area, ...area, gl.COLOR_BUFFER_BIT, gl.NEAREST);
		gl.invalidateFramebuffer(gl.READ_FRAMEBUFFER, [gl.COLOR_ATTACHMENT0]);
		gl.bindFramebuffer(gl.FRAMEBUFFER, null);
	}

	/** Gives its memory back until the next picture. The canvas goes on showing the last one. */
	free() {
		this.#drop();
		// Without another picture nothing else would send this off to the graphics chip
		this.#gl.flush();
	}

	/** The frame has to go as well: it holds on to its buffers. */
	#drop() {
		this.#gl.deleteFramebuffer(this.#frame);
		for (const buffer of this.#buffers) this.#gl.deleteRenderbuffer(buffer);
		this.#frame = null;
		this.#buffers = [];
	}
}

// Talks to the graphics chip: programs, textures, and lists of faces.
const IS_SMOOTH = new URLSearchParams(location.search).get('aa') !== '0';
/** A browser can take the graphics chip away. After this many times in a minute the page waits before it tries again. */
const TRIES = 3, MINUTE = 60_000;
/** The table of quads: five pixels each, 400 quads in a row. shaders.js reads it the same way. */
const QUADS_IN_ROW = 400, PIXELS = 5;
const TEXTURE = 16;

export function openGraphics(canvas) {
	return canvas.getContext('webgl2', { antialias: IS_SMOOTH, powerPreference: 'high-performance' });
}

/** Opens the page again when the chip is taken away (sleep, too many pages). `remember` keeps the place. */
export function reopenWhenLost(canvas, remember) {
	canvas.addEventListener('webglcontextlost', () => {
		const now = Date.now();
		const times = JSON.parse(sessionStorage.lost || '[]').filter(time => now - time < MINUTE);
		remember();
		const reopen = () => {
			if (document.hidden) return;
			document.removeEventListener('visibilitychange', reopen);
			sessionStorage.lost = JSON.stringify([...times, Date.now()]);
			location.reload();
		};
		document.addEventListener('visibilitychange', reopen);
		setTimeout(reopen, times.length < TRIES ? 500 : MINUTE);
	});
}

/** Returns the program, and where its settings are by name. */
export function makeProgram(gl, { vertex, fragment }) {
	const program = gl.createProgram();
	for (const [type, source] of [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]]) {
		const shader = gl.createShader(type);
		gl.shaderSource(shader, source);
		gl.compileShader(shader);
		if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
			throw new Error(gl.getShaderInfoLog(shader) || 'The browser took the graphics away');
		}
		gl.attachShader(program, shader);
	}
	gl.bindAttribLocation(program, 0, 'face');
	gl.linkProgram(program);
	const at = {};
	for (let i = 0; i < gl.getProgramParameter(program, gl.ACTIVE_UNIFORMS); i++) {
		const { name } = gl.getActiveUniform(program, i);
		at[name] = gl.getUniformLocation(program, name);
	}
	return { program, at };
}

/** Puts the shapes of blocks into texture 0 and their pictures into texture 1. Returns both, to be deleted later. */
export function loadTextures(gl, { quads }, pictures) {
	const [x, y, z, ax, ay, az, bx, by, bz, u, v, au, av, bu, bv, picture, tint, side, bits] = quads;
	const count = x.length, isOverlay = bits.map(b => b & 1), isGlass = bits.map(b => b >> 1 & 1);
	// Five pixels of four numbers each, as shaders.js reads them
	const order = [x, y, z, u, ax, ay, az, v, bx, by, bz, au, av, bu, bv, picture, tint, side, isOverlay, isGlass];
	const table = new Float32Array(QUADS_IN_ROW * order.length * Math.ceil(count / QUADS_IN_ROW));
	order.forEach((column, k) => {
		for (let i = 0; i < count; i++) table[i * order.length + k] = column[i];
	});
	const shapes = gl.createTexture();
	gl.activeTexture(gl.TEXTURE0);
	gl.bindTexture(gl.TEXTURE_2D, shapes);
	const wide = QUADS_IN_ROW * PIXELS;
	gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA32F, wide, table.length / wide / 4, 0, gl.RGBA, gl.FLOAT, table);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
	gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);

	const sheet = gl.createTexture(), kind = gl.TEXTURE_2D_ARRAY;
	gl.activeTexture(gl.TEXTURE1);
	gl.bindTexture(kind, sheet);
	gl.texImage3D(kind, 0, gl.RGBA8, TEXTURE, TEXTURE, pictures.byteLength / (TEXTURE * TEXTURE * 4), 0, gl.RGBA,
		gl.UNSIGNED_BYTE, new Uint8Array(pictures));
	gl.generateMipmap(kind);
	gl.texParameteri(kind, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
	gl.texParameteri(kind, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
	const slanted = gl.getExtension('EXT_texture_filter_anisotropic');
	if (slanted) gl.texParameterf(kind, slanted.TEXTURE_MAX_ANISOTROPY_EXT, 4);
	return [shapes, sheet];
}

/** Hands a list of faces over. Each face is one instance of a strip of four corners. */
export function upload(gl, faces) {
	if (!faces.length) return null;
	const layout = gl.createVertexArray(), buffer = gl.createBuffer();
	gl.bindVertexArray(layout);
	gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
	gl.bufferData(gl.ARRAY_BUFFER, faces, gl.STATIC_DRAW);
	gl.enableVertexAttribArray(0);
	gl.vertexAttribIPointer(0, 2, gl.UNSIGNED_INT, 0, 0);
	gl.vertexAttribDivisor(0, 1);
	gl.bindVertexArray(null);
	return { layout, buffer, count: faces.length / 2 };
}

export function discard(gl, list) {
	if (!list) return;
	gl.deleteVertexArray(list.layout);
	gl.deleteBuffer(list.buffer);
}

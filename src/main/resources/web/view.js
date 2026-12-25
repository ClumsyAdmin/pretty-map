// The 3D view of the city. Puts the parts together and draws a picture whenever something changed.
import { Camera } from './camera.js';
import { Chooser } from './choose.js';
import { City } from './city.js';
import { Controls } from './controls.js';
import { Fader } from './fade.js';
import { openGraphics, reopenWhenLost } from './graphics.js';
import { listen } from './news.js';
import { Painter } from './painter.js';
import { Pieces } from './pieces.js';
import { redraw, touch } from './redraw.js';
import { Sharpness } from './sharpness.js';

/** A page around the view may set this: it is told before and after each picture, and keeps its own address. */
const app = window.embedded;
const canvas = document.querySelector('#c');
const gl = openGraphics(canvas);
const PLACE = ['x', 'z', 'd', 'p', 'r'];
/** Sharper than two pixels per point nobody can see. */
const measuring = { density: 2 };
/** While the picture moves: every so many frames. */
const LOOK_AHEAD_EVERY = 8;

let hasDrawn = false;
reopenWhenLost(canvas, () => {
	if (hasDrawn) sessionStorage.back = JSON.stringify(Object.fromEntries(PLACE.map(key => [key, camera[key]])));
});

const city = await City.load();
const camera = new Camera(city);
const painter = new Painter(gl, city);
const pieces = new Pieces(gl, city, showTable);
const chooser = new Chooser(pieces, camera, city);
const fader = new Fader(camera);
const sharpness = new Sharpness();

// The address holds the place, so that it can be shared: #x,z,distance,pitch,turn
function readAddress() {
	const numbers = location.hash.slice(1).split(',').map(Number);
	if (numbers.length < 3 || !numbers.every(Number.isFinite)) return;
	numbers.slice(0, PLACE.length).forEach((number, i) => {
		camera[PLACE[i]] = number;
	});
	touch();
}

function writeAddress() {
	if (!app) history.replaceState(null, '', `#${PLACE.map(key => Math.round(camera[key]))}`);
}

if (!app) {
	readAddress();
	addEventListener('hashchange', readAddress);
}

const back = takeBack();
Object.assign(camera, back);
const controls = new Controls(canvas, camera, writeAddress);

/** The place from before the graphics were lost. */
function takeBack() {
	const kept = sessionStorage.back;
	sessionStorage.removeItem('back');
	try {
		return JSON.parse(kept ?? 'null');
	} catch {
		return null;
	}
}

async function sendShapes() {
	const [shapes] = await city.shapes;
	pieces.showShapes(shapes);
}

/** A worker has read the shapes. */
async function showTable({ table, tints }) {
	const [, pictures] = await city.shapes;
	painter.showShapes(table, tints, pictures);
	touch();
}

async function renew({ shapes, files }) {
	if (await city.refresh(shapes)) await sendShapes();
	pieces.renew(files);
	chooser.findRoots(city);
	await city.refreshTops();
	touch();
}

let last = 0, scriptMs = 0, isHeld = false, hasLookedAhead = false;

function frame(now) {
	if (!isHeld) requestAnimationFrame(frame);
	app?.before(now);
	const dt = Math.min(50, now - last);
	last = now;
	controls.move(dt);
	camera.stand(dt);
	pieces.unpack();
	fitCanvas();
	if (!redraw.isNeeded) {
		sharpness.rest(now);
		if (!hasLookedAhead) lookAhead();
		return;
	}
	redraw.isNeeded = false;
	draw(dt, now);
	scriptMs = performance.now() - now;
}

function draw(dt, now) {
	pieces.frame++;
	camera.aim(canvas.width, canvas.height);
	pieces.startPicture();
	const chosen = chooser.choose(sharpness.value);
	const items = fader.blend(chosen, dt, pieces.frame);
	pieces.ask();
	hasLookedAhead = false;
	if (pieces.frame % LOOK_AHEAD_EVERY === 0) lookAhead();
	const near = painter.draw(items, camera);
	hasDrawn = true;
	pieces.tidy();
	sharpness.count(now, !pieces.isComplete);
	app?.drawn(camera.matrix, camera.eye);
	window.onframe?.(camera.matrix, camera.eye);
	window.stats = { fps: sharpness.framesPerSecond, sharp: sharpness.value, faces: painter.faces, busy: pieces.coming,
		near, tiles: pieces.count, bytes: pieces.measured.bytes };
}

/** Sends for what lies around the picture, once the picture itself is complete. */
function lookAhead() {
	if (!pieces.isComplete) return;
	chooser.lookAhead(sharpness.value);
	pieces.ask();
	hasLookedAhead = true;
}

function fitCanvas() {
	const density = Math.min(devicePixelRatio, measuring.density);
	const width = canvas.clientWidth * density | 0, height = canvas.clientHeight * density | 0;
	if (canvas.width === width && canvas.height === height) return;
	canvas.width = width;
	canvas.height = height;
	touch();
}

/** For measuring: draws frames as fast as it can, waiting for the graphics chip each time. Returns ms per frame. */
function bench(count = 30) {
	const pixel = new Uint8Array(4), times = [];
	isHeld = true;
	for (let i = 0; i < count + 3; i++) {
		camera.r += .3;
		touch();
		const start = performance.now();
		frame(start);
		const script = performance.now() - start;
		gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
		if (i > 2) times.push([performance.now() - start, script]);
	}
	isHeld = false;
	const [ms, script] = times.sort((a, b) => a[0] - b[0])[count >> 1];
	return { ms: +ms.toFixed(1), script: +script.toFixed(1), faces: painter.faces };
}

// For the page around the view, for the names of players, and for tests
window.view = {
	about: city.about, back, cam: camera, canvas, gl, bench, renew, touch,
	P: Object.defineProperties(measuring, {
		only: { get: () => painter.only, set: value => { painter.only = value; } },
		all: { get: () => painter.all, set: value => { painter.all = value; } },
	}),
	hands: controls.hands,
	ground: (x, y) => controls.ground(x, y),
	zoom: (factor, x, y) => controls.zoom(factor, x, y),
	stop: () => controls.stop(),
	heightAt: (x, z, plane) => city.heightAt(x, z, plane),
	eye: () => camera.eye,
	busy: () => pieces.coming,
	isComplete: () => pieces.isComplete,
	faces: () => painter.faces,
	script: () => scriptMs,
	load: () => pieces.measured,
	get matrix() { return camera.matrix; },
	set sharp(value) { sharpness.fix(value); },
};
sendShapes();
listen(city, renew);
requestAnimationFrame(frame);

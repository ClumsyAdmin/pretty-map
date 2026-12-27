// The 3D view of the city. Puts the parts together and draws a picture whenever something changed.
import { Camera } from './camera.js';
import { Chooser } from './choose.js';
import { City } from './city.js';
import { Controls } from './controls.js';
import { Fader } from './fade.js';
import { Film } from './film.js';
import { GLOBE } from './globe.js';
import { openGraphics, reopenWhenLost, whenSeen } from './graphics.js';
import { forNow } from './keep.js';
import { listLayers } from './layers.js';
import { lead } from './lead.js';
import { listen } from './news.js';
import { Painter, startPainter } from './painter.js';
import { Pieces } from './pieces.js';
import { redraw, run, touch, wake } from './redraw.js';
import { Sharpness } from './sharpness.js';
import { travel } from './travel.js';
import { addressOf, listWorlds, LOOKS, readAddress } from './worlds.js';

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
const rememberPlace = () => {
	if (hasDrawn) forNow.set('back', JSON.stringify(Object.fromEntries(PLACE.map(key => [key, camera[key]]))));
};
reopenWhenLost(canvas, rememberPlace);

const programs = startPainter(gl);
const city = await City.load();
const camera = new Camera(city);
if (!app && city.about.title) document.title = city.about.title;
const painter = new Painter(gl, city, programs);
const film = new Film(gl);
const pieces = new Pieces(gl, city, showTable);
const chooser = new Chooser(pieces, camera, city);
const fader = new Fader(camera);
const sharpness = new Sharpness();

/** Where each world was looked at last. */
const places = new Map();

// The address holds the world and the place, so that both can be shared
function goTo(numbers) {
	numbers.slice(0, PLACE.length).forEach((number, i) => {
		camera[PLACE[i]] = number;
	});
	touch();
}

function writeAddress() {
	const address = addressOf(city.worlds, city.about.id, PLACE.map(key => camera[key]));
	if (!app) history.replaceState(null, '', address);
}

const { place } = readAddress(city.worlds);
if (!app && place) goTo(place);
const back = takeBack();
Object.assign(camera, back);
const controls = new Controls(canvas, camera, writeAddress, () => {
	lead.stop();
	travel.stop();
});
travel.onRest = writeAddress;
lead.listeners.push(() => {
	controls.stop();
	controls.keepsMiddle = lead.isTaken;
	if (!lead.isTaken) writeAddress();
});

const markWorld = listWorlds(city.worlds, id => enter(id).then(writeAddress));
let wanted, stopListening, farthest;

/** Opens a world, at a place or where it was looked at last. */
async function enter(id, place) {
	const world = city.worlds.find(world => world.id === id);
	wanted = world;
	if (id !== city.about.id) {
		const fetched = await city.fetch(world, place ?? places.get(id));
		await takeShapes(fetched);
		// Somebody may have chosen yet another one in the meantime
		if (wanted !== world) return;
		places.set(city.about.id, PLACE.map(key => camera[key]));
		stopListening();
		pieces.clear();
		fader.clear();
		city.show(fetched);
		chooser.findRoots(city);
		open();
	}
	controls.stop();
	travel.stop();
	camera.home();
	goTo(place ?? places.get(id) ?? []);
	controls.showPitch();
}

/** Shows which world is open, and hears its news from now on. */
function open() {
	markWorld(city.about.id);
	document.body.style.background = `rgb(${LOOKS[city.about.kind].sky.map(value => Math.round(value * 255))})`;
	// Whoever sees all of the world goes on seeing all of it
	listLayers('globe', city.about.globe ? [GLOBE] : [], () => {
		if (camera.d >= farthest * .9) camera.d = camera.farthest;
		farthest = camera.farthest;
		touch();
	});
	farthest = camera.farthest;
	coverPoles();
	stopListening = listen(city, renew, openNewPage);
}

/** At its poles a planet runs together in one point. */
async function coverPoles() {
	const { about } = city;
	painter.poles = null;
	if (about.globe !== 'whole' || !about.half) return;
	try {
		const { coloursAtPoles } = await import('./poles.js'), [north, south] = await coloursAtPoles(city);
		if (city.about !== about || !north && !south) return;
		painter.poles = [north ?? south, south ?? north];
		touch();
	} catch (error) {
		// It only looks less nice without
		console.warn(error);
	}
}

/** The scripts of this page are from before an update, and may not understand the files of today. */
function openNewPage(version) {
	// Only once, in case something in between still hands out the old page
	if (forNow.get('page') === version) return;
	whenSeen(() => {
		// Without a memory it might open again and again
		if (!forNow.set('page', version)) return;
		rememberPlace();
		location.reload();
	});
}

/** The place from before the graphics were lost. */
function takeBack() {
	const kept = forNow.get('back');
	forNow.remove('back');
	try {
		return JSON.parse(kept ?? 'null');
	} catch {
		return null;
	}
}

async function takeShapes({ shapes, props }) {
	city.about.props = props;
	if (await city.refresh(shapes)) await sendShapes();
}

async function sendShapes() {
	const [shapes] = await city.shapes;
	pieces.showShapes(shapes);
}

function loadShapes() {
	city.loadShapes();
	sendShapes().catch(error => console.warn(error));
}

/** A worker has read the shapes. */
async function showTable({ table, tints, isOther }) {
	const [, pictures] = await city.shapes;
	if (isOther) {
		// With another resource pack the faces of all blocks have other numbers
		pieces.forgetBlocks();
		fader.clear();
	}
	painter.showShapes(table, tints, pictures);
	touch();
}

const shapesAtFirst = city.about.shapes;
city.confirm().then(about => {
	// Unless news were faster
	if (city.about.shapes === shapesAtFirst) lastNews = lastNews.then(() => takeShapes(about));
}).catch(error => console.warn(error));

let lastNews = Promise.resolve();

/** One after the other, or an older change could undo a newer one. */
function renew(change) {
	const { id } = city.about;
	lastNews = lastNews.then(() => take(change, id)).catch(error => console.warn(error));
}

async function take({ shapes, props, files, version, tops }, id) {
	await takeShapes({ shapes, props });
	if (city.about.id !== id) return;
	if (tops) city.heights.change(tops);
	else await city.refreshHeights();
	if (city.about.id !== id) return;
	pieces.renew(files);
	city.version = version;
	chooser.findRoots(city);
	touch();
}

let last = 0, scriptMs = 0, hasLookedAhead = false, mayLoadShapes = false;
/** The first picture comes before any detail that is only nice to have. */
let isFirstHere = false;

const detailNow = () => isFirstHere ? sharpness.detailFrom(camera.lean, canvas.height, painter.faces) : sharpness.detail;

function frame(now) {
	if (app) wake();
	app?.before(now);
	const dt = Math.min(50, now - last);
	last = now;
	controls.move(dt);
	lead.move(camera, dt, now);
	travel.move(camera, dt);
	camera.keepInside();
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
	const chosen = chooser.choose(detailNow());
	const items = fader.blend(chosen, dt, pieces.frame);
	pieces.refresh(items);
	pieces.ask();
	if (mayLoadShapes && chooser.isNearBlocks && !city.shapes) loadShapes();
	hasLookedAhead = false;
	if (pieces.frame % LOOK_AHEAD_EVERY === 0) lookAhead();
	film.begin(sharpness.detail.points);
	const near = painter.draw(items, camera);
	window.view.overlay?.draw(camera, dt);
	film.end();
	hasDrawn = true;
	pieces.tidy();
	sharpness.count(now, pieces.coming > 0);
	app?.drawn(camera.matrix, camera.eye);
	window.view.afterPicture.forEach(tell => tell(now));
	window.stats = { fps: sharpness.framesPerSecond, sharp: sharpness.detail.blocks, faces: painter.faces, busy: pieces.coming + painter.coming,
		near, tiles: pieces.count, bytes: pieces.measured.bytes };
}

/** Sends for what lies around the picture, once the picture itself is complete. */
function lookAhead() {
	if (!pieces.isComplete) return;
	pieces.startAhead();
	chooser.lookAhead(detailNow());
	pieces.ask();
	hasLookedAhead = true;
	if (isFirstHere) return;
	isFirstHere = true;
	touch();
}

function fitCanvas() {
	const density = Math.min(devicePixelRatio, measuring.density, sharpness.detail.density);
	const width = canvas.clientWidth * density | 0, height = canvas.clientHeight * density | 0;
	if (canvas.width === width && canvas.height === height) return;
	canvas.width = width;
	canvas.height = height;
	touch();
}

/** For measuring: draws frames as fast as it can, waiting for the graphics chip each time. Returns ms per frame. */
function bench(count = 30) {
	const pixel = new Uint8Array(4), times = [];
	for (let i = 0; i < count + 3; i++) {
		camera.r += .3;
		touch();
		const start = performance.now();
		frame(start);
		const script = performance.now() - start;
		gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, pixel);
		if (i > 2) times.push([performance.now() - start, script]);
	}
	const [ms, script] = times.sort((a, b) => a[0] - b[0])[count >> 1];
	return { ms: +ms.toFixed(1), script: +script.toFixed(1), faces: painter.faces };
}

// For the page around the view, for parts.js, and for tests
window.view = {
	get about() { return city.about; },
	/** Draws over each picture: markers.js, once there are markers. */
	overlay: null,
	/** Called after each picture, with the time of its frame. */
	afterPicture: [],
	back, enter, cam: camera, canvas, gl, bench, renew, touch,
	P: Object.defineProperties(measuring, {
		only: { get: () => painter.only, set: value => { painter.only = value; } },
		all: { get: () => painter.all, set: value => { painter.all = value; } },
	}),
	hands: controls.hands,
	ground: (x, y) => controls.ground(x, y),
	zoom: (factor, x, y) => controls.zoom(factor, x, y),
	stop: () => controls.stop(),
	/** Lower than it is where the heights are not here yet. `whenHeights` waits for them. */
	heightAt: (x, z, plane) => city.heights.atLeast(x, z, plane),
	whenHeights: (blocks, use) => city.heights.when(blocks, use),
	eye: () => camera.eye,
	busy: () => pieces.coming + painter.coming,
	isComplete: () => pieces.isComplete,
	faces: () => painter.faces,
	script: () => scriptMs,
	load: () => pieces.measured,
	get matrix() { return camera.matrix; },
	set sharp(value) { sharpness.fix(value); },
};
// The first picture comes before the shapes. A map without any pieces must not wait for ever
Promise.race([pieces.hasBegun, new Promise(done => setTimeout(done, 1000))]).then(() => {
	mayLoadShapes = true;
	touch();
});
open();
if (!app) {
	addEventListener('hashchange', () => {
		lead.stop();
		const { world, place } = readAddress(city.worlds);
		enter(world.id, place);
	});
}
run(frame, () => film.free());
// Browsers draw nothing for a page that nobody sees, so it would not even fall asleep, and keep all of the film
document.addEventListener('visibilitychange', () => document.hidden && film.free());

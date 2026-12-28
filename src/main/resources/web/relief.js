// Layers that are painted over the finished city: the night, and three that tell how high things are: colours, lines at even
// heights, and what a higher sea would flood. Until somebody switches one on this is only the list. What paints them,
// night-painter.js and relief-painter.js, loads with the first one that needs it.
import { isShown, listLayers } from './layers.js';
import { touch } from './redraw.js';
import './view.js';

/** No layer of markers can have these ids. They come after all others in the list. */
const layer = (id, name, beside) => ({ id, name, beside, order: Infinity, shown: false });
/** So many blocks can the sea rise. More would leave too little of the slider for each block. */
const RISE = 100;
const TRY_AGAIN = 5000;

const level = document.createElement('div'), slider = document.createElement('input'), told = document.createElement('output');
level.id = 'level';
slider.type = 'range';
slider.setAttribute('aria-label', 'Height of the sea');
level.append(slider, told);

const NIGHT = layer(':night', 'Night');
const COLOURS = layer(':colours', 'Height colours'), LINES = layer(':lines', 'Contour lines'), SEA = layer(':sea', 'Sea level', level);
/** Only this kind of world has a sea of water that could rise. */
const layersOf = ({ kind }) => (kind === 'land' ? [NIGHT, COLOURS, LINES, SEA] : [COLOURS, LINES]);

let world, hasPainted = false, copyDepth;

/** Something that loads once it is wanted. `make` gives what paints it. */
class Late {
	painter = null;
	#make;
	#isLoading = false;

	constructor(make) {
		this.#make = make;
	}

	async load() {
		if (this.painter || this.#isLoading) return;
		this.#isLoading = true;
		try {
			({ copyDepth } = await import('./city-depth.js'));
			this.painter = await this.#make(view.gl);
		} catch (error) {
			console.warn(error);
			await new Promise(done => setTimeout(done, TRY_AGAIN));
		}
		this.#isLoading = false;
		show();
	}
}

const heights = new Late(async gl => (await import('./relief-painter.js')).makeReliefPainter(gl));
const night = new Late(async gl => (await import('./night-painter.js')).makeNightPainter(gl));

const relief = {
	draw(camera, film, city) {
		const now = wanted(), { gl, about } = view, depths = copyDepth(gl, camera, film, city, now.isNight && camera.blocksPerPixel < (night.painter?.roomsUntil ?? 0));
		if (now.isNight) night.painter?.draw(camera, about, depths);
		if (now.isHeights) heights.painter?.draw(camera, about, depths, now);
	},
};

function wanted() {
	const [isNight, colours, lines, sea] = [NIGHT, COLOURS, LINES, SEA].map(each => layersOf(view.about).includes(each) && isShown(each));
	return { isNight, isHeights: colours || lines || sea, colours, lines, sea: sea ? slider.valueAsNumber : null };
}

function show() {
	const { isNight, isHeights, sea } = wanted();
	level.hidden = sea === null;
	if (isHeights) heights.load();
	if (isNight) night.load();
	else night.painter?.rest();
	const isAny = Boolean(isNight && night.painter || isHeights && heights.painter);
	view.relief = isAny ? relief : null;
	if (isAny || hasPainted) touch();
	hasPainted = isAny;
}

/** Begins with the sea as it is. */
function open() {
	world = view.about.id;
	const { sea } = view.about;
	Object.assign(slider, { min: sea, max: sea + RISE, value: sea });
	told.textContent = sea;
	listLayers('relief', layersOf(view.about), show);
	show();
}

slider.addEventListener('input', () => {
	told.textContent = slider.value;
	touch();
});
view.afterPicture.push(() => {
	if (view.about.id !== world) open();
});
open();

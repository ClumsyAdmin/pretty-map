// Three layers that tell how high things are: colours, lines at even heights, and what a higher sea would flood. Until
// somebody switches one on this is only the list. relief-painter.js, which paints them, loads with the first one.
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

const COLOURS = layer(':colours', 'Height colours'), LINES = layer(':lines', 'Contour lines'), SEA = layer(':sea', 'Sea level', level);
/** Only this kind of world has a sea of water that could rise. */
const layersOf = ({ kind }) => (kind === 'land' ? [COLOURS, LINES, SEA] : [COLOURS, LINES]);

let world, painter = null, isLoading = false, hasPainted = false;

const relief = {
	draw(camera, film, city) {
		painter.draw(camera, film, city, view.about, wanted());
	},
};

function wanted() {
	const [colours, lines, sea] = [COLOURS, LINES, SEA].map(each => layersOf(view.about).includes(each) && isShown(each));
	return { colours, lines, sea: sea ? slider.valueAsNumber : null };
}

function show() {
	const { colours, lines, sea } = wanted(), isAny = colours || lines || sea !== null;
	level.hidden = sea === null;
	if (isAny && !painter) load();
	view.relief = isAny && painter ? relief : null;
	if (isAny || hasPainted) touch();
	hasPainted = isAny;
}

async function load() {
	if (isLoading) return;
	isLoading = true;
	try {
		const { makeReliefPainter } = await import('./relief-painter.js');
		painter = await makeReliefPainter(view.gl);
	} catch (error) {
		console.warn(error);
		await new Promise(done => setTimeout(done, TRY_AGAIN));
	}
	isLoading = false;
	show();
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

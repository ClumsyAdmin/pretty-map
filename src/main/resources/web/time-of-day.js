// How light the map is: day, night, or as light as it is in the world now. The server says what time it is there once, and
// again when that jumps. In between a clock runs here, and the picture changes only while it gets dark or light. The strip with
// the coordinates also shows the time.
import { forGood } from './keep.js';
import { parts } from './parts.js';

const KEY = 'time-of-day', KINDS = { day: 'Day', night: 'Night', world: 'World time' };
const TICK_MS = 50, DAY = 24_000;
/** From when until when it gets dark, and light again, in ticks as in the game. */
const DUSK = [12_040, 13_670], DAWN = [22_330, 23_960];
/** So many pictures until it is dark. Nobody sees the difference between two. */
const STEPS = 40;

/** The day begins at six in the morning. The clock shows every fifth minute, which is about every four seconds. */
const MORNING = 6, HOUR = 1000, MINUTES = 5, SHOWN = HOUR * MINUTES / 60;

const clock = document.querySelector('#clock'), row = document.createElement('div');
const buttons = Object.entries(KINDS).map(([kind, name]) => {
	const button = document.createElement('button');
	button.type = 'button';
	button.textContent = name;
	button.addEventListener('click', () => {
		chosen = kind;
		forGood.set(KEY, kind);
		renew();
	});
	return [kind, button];
});
row.id = 'time';
row.setAttribute('role', 'group');
row.setAttribute('aria-label', 'Time of day');
row.append(...buttons.map(([, button]) => button));

let chosen = forGood.get(KEY), told = null, timer, clockTimer, onChange = () => { };
if (!(chosen in KINDS)) chosen = null;

const kindNow = () => chosen ?? view.about.timeOfDay ?? 'day';
const timeNow = () => (told.time + (told.runs ? (Date.now() - told.at) / TICK_MS : 0)) % DAY;
const passed = (time, [from, to]) => Math.min(1, Math.max(0, (time - from) / (to - from)));

/** From 0 for day to 1 for night. */
export function darkness() {
	const kind = kindNow();
	if (kind !== 'world') return kind === 'night' ? 1 : 0;
	if (!told) return 0;
	const time = timeNow();
	return Math.round((passed(time, DUSK) - passed(time, DAWN)) * STEPS) / STEPS;
}

/** How many ticks it stays as light as it is. */
function ticksLeft(time) {
	const next = [DUSK, DAWN].find(([, to]) => time < to);
	if (!next) return DAY - time;
	const [from, to] = next;
	return time < from ? from - time : (to - from) / STEPS;
}

function renew() {
	clearTimeout(timer);
	const kind = kindNow();
	for (const [each, button] of buttons) button.setAttribute('aria-pressed', each === kind);
	if (kind === 'world' && told?.runs) timer = setTimeout(renew, Math.ceil(ticksLeft(timeNow())) * TICK_MS);
	onChange();
}

/** Only its text changes, so the picture is not drawn for it. */
function showClock() {
	clearTimeout(clockTimer);
	clock.hidden = !told || view.about.kind !== 'land';
	if (clock.hidden) return;
	const time = timeNow(), step = Math.floor(time / SHOWN + 1e-6), minutes = step * MINUTES + MORNING * 60;
	clock.textContent = [minutes / 60 % 24, minutes % 60].map(part => String(Math.floor(part)).padStart(2, '0')).join(':');
	if (told.runs) clockTimer = setTimeout(showClock, Math.ceil((step + 1) * SHOWN - time) * TICK_MS);
}

/** What stands in the list of layers. `change` is called whenever it may be darker or lighter than before. */
export function timeRow(change) {
	onChange = change;
	parts.on(':time', {
		hear(news) {
			told = { ...news, at: Date.now() };
			showClock();
			renew();
		},
		forget() {
			told = null;
			clearTimeout(timer);
			showClock();
		},
	});
	renew();
	return row;
}

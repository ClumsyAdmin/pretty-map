// Hears from the server what was built and where players are.
import { wake } from './redraw.js';
import { roster } from './roster.js';

export function listen(city, onChange) {
	const news = new EventSource('live');
	let wasBroken = false;
	news.addEventListener('change', event => onChange(JSON.parse(event.data)));
	news.addEventListener('players', event => roster.replace(JSON.parse(event.data)));
	news.addEventListener('moved', event => roster.move(JSON.parse(event.data)));
	for (const kind of ['players', 'moved']) news.addEventListener(kind, wake);
	news.onerror = () => {
		wasBroken = true;
	};
	news.onopen = async () => {
		if (!wasBroken) return;
		wasBroken = false;
		// The page may have missed something in the meantime
		const missed = await city.missed();
		if (missed.files.length || missed.shapes !== city.about.shapes) onChange(missed);
	};
}

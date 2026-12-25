// Hears from the server what was built and where players are.
import { roster } from './roster.js';

/** Returns a function that stops listening. */
export function listen(city, onChange) {
	const news = new EventSource(`live?world=${city.about.id}`);
	let wasBroken = false;
	news.addEventListener('change', event => onChange(JSON.parse(event.data)));
	news.addEventListener('players', event => roster.replace(JSON.parse(event.data)));
	news.addEventListener('moved', event => roster.move(JSON.parse(event.data)));
	news.onerror = () => {
		wasBroken = true;
	};
	news.onopen = async () => {
		if (!wasBroken) return;
		wasBroken = false;
		// The page may have missed something in the meantime
		const missed = await city.missed();
		if (news.readyState !== EventSource.CLOSED && (missed.files.length || missed.shapes !== city.about.shapes)) onChange(missed);
	};
	return () => {
		news.close();
		roster.replace([]);
	};
}

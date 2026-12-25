// Hears from the server what was built, where players are, and which markers there are.
import { followMarkers } from './marker-book.js';
import { wake } from './redraw.js';
import { roster } from './roster.js';

const LATER = 5000;

/** Returns a function that stops listening. */
export function listen(city, onChange) {
	const markers = followMarkers(city.about.id);
	let news, waiting, wasBroken = false;

	function connect() {
		news = new EventSource(`live?world=${city.about.id}`);
		news.addEventListener('change', event => onChange(JSON.parse(event.data)));
		news.addEventListener('players', event => roster.replace(JSON.parse(event.data)));
		news.addEventListener('moved', event => roster.move(JSON.parse(event.data)));
		news.addEventListener('markers', event => markers.hear(JSON.parse(event.data)));
		for (const kind of ['players', 'moved']) news.addEventListener(kind, wake);
		news.onopen = catchUp;
		news.onerror = () => {
			wasBroken = true;
			// Browsers try again by themselves, but not after a web server in front has answered with an error
			if (news.readyState === EventSource.CLOSED) waiting = setTimeout(connect, LATER);
		};
	}

	/** The page may have missed something while it was not connected. */
	async function catchUp() {
		if (!wasBroken) return;
		wasBroken = false;
		const missed = await city.missed();
		if (news.readyState !== EventSource.CLOSED && (missed.files.length || missed.shapes !== city.about.shapes)) onChange(missed);
	}

	connect();
	return () => {
		clearTimeout(waiting);
		news.close();
		markers.stop();
		roster.replace([]);
	};
}

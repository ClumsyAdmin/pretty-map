// Hears from the server what was built, where players are, and which markers there are.
import { followMarkers } from './marker-book.js';
import { wake } from './redraw.js';
import { roster } from './roster.js';

const LATER = 5000;

/** Returns a function that stops listening. */
export function listen(city, onChange) {
	const markers = followMarkers(city.about.id);
	let news, waiting, wasLost = false;

	function connect() {
		news = new EventSource(`live?world=${city.about.id}`);
		news.addEventListener('change', event => onChange(JSON.parse(event.data)));
		news.addEventListener('players', event => roster.replace(JSON.parse(event.data)));
		news.addEventListener('moved', event => roster.move(JSON.parse(event.data)));
		news.addEventListener('markers', event => markers.hear(JSON.parse(event.data)));
		for (const kind of ['players', 'moved']) news.addEventListener(kind, wake);
		news.addEventListener('version', event => catchUp(+event.data));
		news.onerror = () => {
			wasLost = true;
			// Browsers try again by themselves, but not after a web server in front has answered with an error
			if (news.readyState === EventSource.CLOSED) waiting = setTimeout(connect, LATER);
		};
	}

	/** The page may have missed something before it was connected, or while it was not. */
	async function catchUp(version) {
		// A server that was started again may have another resource pack, even with the same files
		if (version <= city.version && !wasLost) return;
		wasLost = false;
		const missed = await city.missed();
		if (news.readyState !== EventSource.CLOSED) onChange(missed);
	}

	connect();
	return () => {
		clearTimeout(waiting);
		news.close();
		markers.stop();
		roster.replace([]);
	};
}

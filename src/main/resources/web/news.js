// Hears from the server what was built, which markers there are, and what modules have to say.
import { followMarkers } from './marker-book.js';
import { parts } from './parts.js';

const LATER = 5000;
/** The folder that this script came from, which is another one after each update of the plugin. */
const OWN_PAGE = import.meta.url.match(/\/page\/([0-9a-f]+)\//)?.[1];

/** Returns a function that stops listening. `onUpdate` is told when the plugin is another one than this page came from. */
export function listen(city, onChange, onUpdate) {
	const markers = followMarkers(city.about.id);
	let news, waiting, wasLost = false;

	function connect() {
		news = new EventSource(`live?world=${city.about.id}`);
		news.addEventListener('page', event => OWN_PAGE && event.data !== OWN_PAGE && onUpdate(event.data));
		news.addEventListener('change', event => onChange(JSON.parse(event.data)));
		news.addEventListener('part', event => parts.tell(JSON.parse(event.data)));
		news.addEventListener('markers', event => markers.hear(JSON.parse(event.data)));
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
		parts.forget();
	};
}

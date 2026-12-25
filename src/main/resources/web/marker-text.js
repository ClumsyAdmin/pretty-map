// Turns the text of a marker into parts of the page. It is never read as HTML, so it cannot do anything to the page.
// **bold**, *slanted*, [link](https://...) and line breaks work, and \ shows the next character as it is.
const PARTS = /\\([^])|\*\*|\*|\[((?:\\[^]|[^\]\\])*)\]\((https?:\/\/[^\s()]+)\)|\n|[^\\*[\n]+|[^]/g;
const TAGS = { '**': 'strong', '*': 'em' };

export function readText(text) {
	const all = document.createDocumentFragment(), open = [{ element: all }];
	const parts = [...text.matchAll(PARTS)];
	parts.forEach((part, i) => {
		const [whole, plain, name, address] = part, into = open.at(-1).element;
		if (TAGS[whole]) {
			const isLast = open.at(-1).mark === whole;
			const isOpen = open.some(({ mark }) => mark === whole);
			if (isLast) {
				open.pop();
			} else if (!isOpen && parts.slice(i + 1).some(later => later[0] === whole)) {
				const element = document.createElement(TAGS[whole]);
				into.append(element);
				open.push({ mark: whole, element });
			} else {
				into.append(whole);
			}
		} else if (address) {
			const link = document.createElement('a');
			link.href = address;
			link.target = '_blank';
			link.rel = 'noopener noreferrer nofollow';
			link.textContent = name.replace(/\\([^])/g, '$1') || address;
			into.append(link);
		} else if (whole === '\n') {
			into.append(document.createElement('br'));
		} else {
			into.append(plain ?? whole);
		}
	});
	return all;
}

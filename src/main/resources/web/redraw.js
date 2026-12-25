// The picture is only drawn when something changed. Whoever changes something says so here.
export const redraw = { isNeeded: true };

export function touch() {
	redraw.isNeeded = true;
}

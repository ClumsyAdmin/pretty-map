// Players on the map: their names, the list of them, following one, and finding them. PrettyMap loads this file and
// players.css, and names.js and the others from here.
import { parts } from '../parts.js';
import { showFace } from './faces.js';
import { follow } from './follow.js';
import './list.js';
import './names.js';
import { roster } from './roster.js';

parts.finders.push({
	kind: 'Player',
	all: () => roster.players.map(player => ({
		name: player.name,
		choose: () => follow.start(player.id),
		decorate: button => showFace(button, player),
	})),
});

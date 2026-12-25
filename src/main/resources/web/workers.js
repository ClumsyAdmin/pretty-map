// The workers that turn files into faces. They start as soon as this file is here, while the city is still on its way.
const count = Math.min(4, Math.max(2, (navigator.hardwareConcurrency || 4) - 2));

export const workers = Array.from({ length: count }, () => new Worker('mesher.js', { type: 'module' }));

# Tried and left out

Ideas that were built or measured and did not go in, so that nobody has to find out again. Times are from one Mac with an
M4 and simulated lines.

## Brotli for the map files over https (December 2026)

Browsers take brotli over https, and it packs tighter than gzip. It was built in full with brotli4j 1.24.0 at quality 10:
files were packed while there was nothing to draw and kept beside the gzip ones, and gzip stayed for everybody else. The code
is on the branch `brotli`.

Opening the city on a line of 5 Mbit with a round trip of 150 ms, in Chrome, median of 7:

| | gzip | brotli |
| --- | --- | --- |
| First picture | 683 ms | 668 ms |
| Half of all faces | 5.96 s | 4.25 s |
| Complete picture | 8.37 s | 7.30 s |
| Sent | 4.99 MB | 4.32 MB |
| Files of the levels on disk | 59.2 MB | 109.7 MB |
| Plugin | 4.26 MB | 5.57 MB |

Why it was left out:

- It nearly doubles the space the map takes, and the first picture comes no sooner.
- It needs a native library for each kind of computer. It was never run on Linux or Windows, nor behind Cloudflare, nginx or
  Caddy.
- Packing this city takes about two more minutes of one core.

Other ways: no maintained encoder in pure Java was found. zstd saves less on most files (48.7 MB for the whole map, brotli
47.7 MB), only the newest Safari takes it, and Cloudflare does not ask the server behind it for zstd.

What would change this: many visitors on slow lines, or a way to keep only one of the two copies on disk.

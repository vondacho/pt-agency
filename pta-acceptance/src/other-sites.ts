import type { IncomingMessage, ServerResponse } from 'node:http';

/** The map server, at an address of its own as the real one: every tile is the same. */
export const MAP_HOST = 'map.test';

export function mapTile(_req: IncomingMessage, res: ServerResponse): void {
  res.setHeader('Content-Type', 'image/svg+xml');
  res.end('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 4 3"><path fill="#7a9" d="M0 0h4v3H0z"/></svg>');
}

/** Somebody else's site, which shows a portal inside its own page. */
export const ELSEWHERE_HOST = 'elsewhere.test';

export function elsewhere(req: IncomingMessage, res: ServerResponse): void {
  res.setHeader('Content-Type', 'text/html; charset=utf-8');
  res.end(`<!doctype html><html lang="en"><title>You won!</title><h1>Click here</h1><iframe src="http://localhost:${req.socket.localPort}/"></iframe></html>`);
}

import type { Request, Response } from 'express';
import type { Bytes } from '@pta/portal-kit';

/**
 * Answers a file of a digital product, whole or the part asked for: browsers play sounds and videos by parts (Safari
 * plays no other). Never kept by shared caches, never taken for anything but its type.
 */
export function sendFile(req: Request, res: Response, file: Bytes, name?: string): void {
  const size = file.data.length;
  res.set({
    'Content-Type': file.contentType, 'Cache-Control': 'private, no-cache', 'X-Content-Type-Options': 'nosniff', 'Accept-Ranges': 'bytes',
    'Content-Disposition': name ? `inline; filename*=UTF-8''${encodeURIComponent(name).replace(/['()*]/g, (c) => `%${c.charCodeAt(0).toString(16)}`)}` : 'inline',
  });
  // the browser's own reader of PDFs is a page, with scripts
  if (file.contentType === 'application/pdf') res.set('Content-Security-Policy', "frame-ancestors 'none'");
  const ranges = req.range(size, { combine: true });
  if (ranges === -1) return void res.status(416).set('Content-Range', `bytes */${size}`).end();
  // several parts at once, or an unreadable range: the whole file, as allowed
  if (!Array.isArray(ranges) || ranges.type !== 'bytes' || ranges.length !== 1) return void res.end(file.data);
  const { start, end } = ranges[0];
  res.status(206).set({ 'Content-Range': `bytes ${start}-${end}/${size}`, 'Content-Length': String(end - start + 1) })
    .end(file.data.subarray(start, end + 1));
}

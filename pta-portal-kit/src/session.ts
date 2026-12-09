import { createCipheriv, createDecipheriv, createHash, randomBytes } from 'node:crypto';
import type { Request, Response } from 'express';

/**
 * Seals values for cookies: AES-256-GCM, the key derived from a secret (the portal's client secret by default, as
 * Quarkus did): what the browser holds it can neither read nor change.
 */
export class SessionCodec {
  private readonly key: Buffer;

  constructor(secret: string) {
    if (!secret) throw new Error('a session secret is required');
    this.key = createHash('sha256').update(`pta-portal-session:${secret}`).digest();
  }

  seal(value: unknown): string {
    const iv = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', this.key, iv);
    const data = Buffer.concat([cipher.update(JSON.stringify(value), 'utf8'), cipher.final()]);
    return Buffer.concat([iv, cipher.getAuthTag(), data]).toString('base64url');
  }

  open<T>(sealed: string | undefined): T | undefined {
    if (!sealed) return undefined;
    try {
      const bytes = Buffer.from(sealed, 'base64url');
      const decipher = createDecipheriv('aes-256-gcm', this.key, bytes.subarray(0, 12));
      decipher.setAuthTag(bytes.subarray(12, 28));
      const text = Buffer.concat([decipher.update(bytes.subarray(28)), decipher.final()]).toString('utf8');
      return JSON.parse(text) as T;
    } catch {
      return undefined;
    }
  }
}

/** The request's cookies, by name. */
export function cookies(req: Request): Map<string, string> {
  const found = new Map<string, string>();
  for (const part of (req.headers.cookie ?? '').split(';')) {
    const at = part.indexOf('=');
    if (at < 0) continue;
    const name = part.substring(0, at).trim();
    if (!name || found.has(name)) continue;
    let value = part.substring(at + 1).trim();
    if (value.startsWith('"') && value.endsWith('"')) value = value.slice(1, -1);
    try {
      found.set(name, decodeURIComponent(value));
    } catch {
      found.set(name, value);
    }
  }
  return found;
}

export interface CookieOptions {
  secure: boolean;
  path?: string;
  /** seconds; none: until the browser closes */
  maxAge?: number;
}

const CHUNK = 3500;

/**
 * A value too long for one cookie, in several: {@code name}, {@code name_1}, ... (an ID token and a refresh token are
 * a few kilobytes). Chunks left from a longer value are removed.
 */
export function writeChunked(req: Request, res: Response, name: string, value: string, options: CookieOptions): void {
  const parts: string[] = [];
  for (let i = 0; i < value.length; i += CHUNK) parts.push(value.substring(i, i + CHUNK));
  parts.forEach((part, i) => res.cookie(chunkName(name, i), part, cookieOptions(options)));
  clearChunks(req, res, name, options, parts.length);
}

export function readChunked(req: Request, name: string): string | undefined {
  const all = cookies(req);
  const first = all.get(name);
  if (first === undefined) return undefined;
  let value = first;
  for (let i = 1; all.has(chunkName(name, i)); i++) value += all.get(chunkName(name, i));
  return value;
}

/** Removes the cookie and its chunks from {@code from} on. */
export function clearChunks(req: Request, res: Response, name: string, options: CookieOptions, from = 0): void {
  const all = cookies(req);
  for (let i = from; all.has(chunkName(name, i)); i++) {
    res.clearCookie(chunkName(name, i), cookieOptions({ ...options, maxAge: undefined }));
  }
}

function chunkName(name: string, i: number): string {
  return i === 0 ? name : `${name}_${i}`;
}

function cookieOptions(options: CookieOptions) {
  return {
    httpOnly: true,
    sameSite: 'lax' as const,
    secure: options.secure,
    path: options.path ?? '/',
    ...(options.maxAge !== undefined ? { maxAge: options.maxAge * 1000 } : {}),
  };
}

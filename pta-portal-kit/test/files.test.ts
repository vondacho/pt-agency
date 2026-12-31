import express from 'express';
import request from 'supertest';
import { describe, expect, it } from 'vitest';
import { sendFile } from '../src/index.ts';

const file = (contentType: string) => ({ data: Buffer.from('0123456789'), contentType });
const app = express();
app.get('/song', (req, res) => sendFile(req, res, file('audio/mpeg'), "L'été (1).mp3"));
app.get('/guide', (req, res) => sendFile(req, res, file('application/pdf')));

describe('a file of a digital product', () => {
  it('is sent whole, under its name, and kept by nobody else', async () => {
    const answer = await request(app).get('/song').expect(200).expect('Content-Type', 'audio/mpeg').expect('Accept-Ranges', 'bytes')
      .expect('Cache-Control', 'private, no-cache').expect('X-Content-Type-Options', 'nosniff')
      .expect('Content-Disposition', "inline; filename*=UTF-8''L%27%C3%A9t%C3%A9%20%281%29.mp3");
    expect(answer.body.toString()).toBe('0123456789');
  });

  it('is sent by parts to the players that ask so', async () => {
    const part = await request(app).get('/song').set('Range', 'bytes=2-4').expect(206).expect('Content-Range', 'bytes 2-4/10').expect('Content-Length', '3');
    expect(part.body.toString()).toBe('234');
    await request(app).get('/song').set('Range', 'bytes=7-').expect(206).expect('Content-Range', 'bytes 7-9/10');
    await request(app).get('/song').set('Range', 'bytes=50-').expect(416).expect('Content-Range', 'bytes */10');
    // several parts at once: whole, as allowed
    await request(app).get('/song').set('Range', 'bytes=0-1,5-6').expect(200);
  });

  it('is shown by no other site when it is a PDF', async () => {
    await request(app).get('/guide').expect('Content-Security-Policy', "frame-ancestors 'none'").expect('Content-Disposition', 'inline');
  });
});

import { HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { problemDetail, ptaRequestHeader } from './api';
import './words.fixture';

describe('the header of a change', () => {
  it('goes with the changes asked of the portal, and nothing else', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([ptaRequestHeader])), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpClient);
    const server = TestBed.inject(HttpTestingController);
    http.get('/api/things').subscribe();
    http.post('/api/things', {}).subscribe();
    http.delete('/api/things/1').subscribe();
    http.post('https://elsewhere.test/api/things', {}).subscribe();
    const sent = server.match(() => true).map(({ request }) => [request.method, request.url, request.headers.get('X-PTA-Request')]);
    expect(sent).toEqual([
      ['GET', '/api/things', null], ['POST', '/api/things', '1'], ['DELETE', '/api/things/1', '1'],
      ['POST', 'https://elsewhere.test/api/things', null],
    ]);
  });
});

describe('the message of a failed call', () => {
  const failed = (status: number, error?: unknown) => problemDetail(new HttpErrorResponse({ status, error }));

  it('is the portal\'s for the codes it knows, with their values', () => {
    expect(failed(409, { code: 'SoldOut', detail: 'the server\'s words' })).toBe('Sold out.');
    expect(failed(400, { code: 'TooMany', values: { max: '5' } })).toBe('No more than 5.');
  });

  it('is the problem\'s detail for the others', () => {
    expect(failed(409, { code: 'Unheard', detail: 'the server\'s words' })).toBe('the server\'s words');
    expect(failed(409, { code: 'constructor' })).toBe('Something went wrong.');
  });

  it('tells who is signed out, or not allowed', () => {
    expect([failed(401), failed(403, { code: 'SoldOut' })]).toEqual(['Sign in again.', 'Not allowed.']);
  });

  it('is a general one for anything else', () => {
    expect([failed(502, null), failed(500, 'oops'), problemDetail(new Error('no'))]).toEqual(Array(3).fill('Something went wrong.'));
  });
});

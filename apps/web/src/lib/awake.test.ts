import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError, refreshSession } from './api';
import { STILL_STARTING, useServer, WAKE_WAITS } from './awake';
import { useSession } from './session';

const asleep = (html = false) => new Response(html ? '<!DOCTYPE html><title>Just a moment...</title>' : 'Too Many Requests\n', { status: 429, headers: { 'content-type': html ? 'text/html; charset=UTF-8' : 'text/plain; charset=utf-8' } });
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json; charset=utf-8' } });

/** a pretend server that sleeps for a while, then answers */
let wakesAt = 0;
let answer: () => Response;
const calls: string[] = [];
beforeEach(() => {
  vi.useFakeTimers();
  calls.length = 0;
  useServer.setState({ state: 'awake' });
  useSession.getState().setToken(null);
  vi.stubGlobal('fetch', vi.fn(async (url: string) => {
    calls.push(url);
    if (Date.now() < wakesAt) return asleep(calls.length % 2 === 0);
    return url === '/api/health' ? json(200, { ok: true }) : answer();
  }));
});
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe('a sleeping server', () => {
  it('is waited for, then the same call is sent again', async () => {
    wakesAt = Date.now() + 20_000;
    answer = () => json(200, { n: 1 });
    const p = api('/me');
    await vi.advanceTimersByTimeAsync(6_000);
    expect(useServer.getState().state).toBe('starting');
    await vi.advanceTimersByTimeAsync(30_000);
    expect(await p).toEqual({ n: 1 });
    expect(useServer.getState().state).toBe('awake');
    expect(calls).toEqual(['/api/me', '/api/health', '/api/health', '/api/health', '/api/me']);
  });

  it('is asked once for many calls waiting together', async () => {
    wakesAt = Date.now() + 4_000;
    answer = () => json(200, {});
    const all = Promise.all(['/a', '/b', '/c'].map((x) => api(x)));
    await vi.advanceTimersByTimeAsync(6_000);
    await all;
    expect(calls.filter((c) => c === '/api/health')).toHaveLength(1);
  });

  it('that stays asleep is not called too many tries', async () => {
    wakesAt = Infinity;
    const p = api('/auth/login', { body: {} }).catch((e: unknown) => e);
    await vi.advanceTimersByTimeAsync(WAKE_WAITS.reduce((a, b) => a + b, 0) + 1_000);
    const e = (await p) as ApiError;
    expect(e.message).toBe(STILL_STARTING);
    expect(useServer.getState().state).toBe('asleep');
  });

  it('is not waited for when the app starts, but is on the sign-in page', async () => {
    wakesAt = Date.now() + 4_000;
    answer = () => json(200, { accessToken: 'A1' });
    expect(await refreshSession(false)).toBe(false);
    expect(calls).toEqual(['/api/auth/refresh']);
    await vi.advanceTimersByTimeAsync(1);
    const p = refreshSession();
    await vi.advanceTimersByTimeAsync(6_000);
    expect(await p).toBe(true);
    expect(useSession.getState().accessToken).toBe('A1');
  });
});

it("our own server's too many tries is said at once and not sent again", async () => {
  wakesAt = 0;
  answer = () => json(429, { statusCode: 429, message: 'ThrottlerException: Too Many Requests' });
  await expect(api('/auth/login', { body: {} })).rejects.toThrow('Too many tries. Wait a minute and try again.');
  expect(calls).toEqual(['/api/auth/login']);
});

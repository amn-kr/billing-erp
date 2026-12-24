import { create } from 'zustand';

/**
 * The free live server sleeps when unused, and the hosting (Render) sometimes refuses to wake it: it answers
 * 429 itself, as plain text or a web page, and the call never reaches our server. That is not "too many tries".
 * The app waits, asks again by itself, and then sends the same call once more (safe for a save too: the refused
 * one was never seen). Our own server's refusals are always JSON and are left alone.
 */
export const isAsleep = (r: Response): boolean => r.status === 429 && !(r.headers.get('content-type') ?? '').includes('application/json');

export const STARTING = 'The server is starting. This can take a minute or two.';
export const STILL_STARTING = 'The server is still starting. Try again in a minute.';

/** 'starting' while the app waits for the server, 'asleep' when it stopped waiting (the sign-in page says so) */
export const useServer = create<{ state: 'awake' | 'starting' | 'asleep' }>(() => ({ state: 'awake' }));
const say = (state: 'awake' | 'starting' | 'asleep') => { if (useServer.getState().state !== state) useServer.setState({ state }); };

/** pauses between tries: about two minutes in all */
export const WAKE_WAITS = [5_000, 10_000, 15_000, 20_000, 20_000, 25_000, 25_000];
let waking: Promise<boolean> | null = null;

/** Waits until the server answers; false when it is still asleep. Many calls at once share one wait. */
function wake(): Promise<boolean> {
  waking ??= (async () => {
    say('starting');
    try {
      for (const ms of WAKE_WAITS) {
        await new Promise((ok) => setTimeout(ok, ms));
        // no internet: the waiting call is sent again and says so itself
        const r = await fetch('/api/health').catch(() => null);
        if (!r || !isAsleep(r)) return true;
      }
      return false;
    } finally {
      waking = null;
    }
  })();
  return waking;
}

/** fetch, but a sleeping server is waited for. Still asleep after that: the hosting's 429 comes back (see isAsleep). */
export async function fetchAwake(url: string, init?: RequestInit): Promise<Response> {
  let r = await fetch(url, init);
  for (let again = 0; again < 2 && isAsleep(r); again++) {
    if (!(await wake())) break;
    r = await fetch(url, init);
  }
  say(isAsleep(r) ? 'asleep' : 'awake');
  return r;
}

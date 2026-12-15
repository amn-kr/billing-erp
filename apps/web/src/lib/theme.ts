/**
 * Light or dark look (owner's request, 15 Dec 2026): the sun / moon button in the top bar. Kept on this
 * computer, like the colour combination. Until the button is pressed the app follows the computer's own
 * setting, as before. The colours themselves are the theme's (:root[data-theme] in styles/).
 */
import { create } from 'zustand';
import { desktop } from './desktop';

export type Theme = 'light' | 'dark';
const KEY = 'erp-theme';
const DARK = '(prefers-color-scheme: dark)';

const asTheme = (v: unknown): Theme | null => (v === 'light' || v === 'dark' ? v : null);
const saved = (): Theme | null => { try { return asTheme(localStorage.getItem(KEY)); } catch { return null; } };
const system = (): Theme => (typeof window !== 'undefined' && window.matchMedia?.(DARK).matches ? 'dark' : 'light');

interface ThemeState {
  /** the person's choice; null: follow the computer */
  chosen: Theme | null;
  /** what the computer itself is set to */
  system: Theme;
}
export const useThemeStore = create<ThemeState>(() => ({ chosen: null, system: 'light' }));

function show(chosen: Theme | null) {
  if (chosen) document.documentElement.dataset.theme = chosen;
  else delete document.documentElement.dataset.theme;
  useThemeStore.setState({ chosen });
  // the Windows app's title bar (older versions of the app don't have this)
  void desktop()?.setTheme?.(chosen)?.catch(() => {});
}

/** Before the first paint: the saved choice; then follow the computer and the other open tabs. */
export function startTheme() {
  useThemeStore.setState({ system: system() });
  show(saved());
  window.matchMedia?.(DARK).addEventListener('change', () => useThemeStore.setState({ system: system() }));
  window.addEventListener('storage', (e) => { if (e.key === KEY) show(asTheme(e.newValue)); });
}

export function setTheme(t: Theme) {
  try { localStorage.setItem(KEY, t); } catch { /* private window: until the page is closed */ }
  show(t);
}

/** The look on screen now. */
export const useTheme = (): Theme => useThemeStore((s) => s.chosen ?? s.system);

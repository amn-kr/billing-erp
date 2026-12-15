// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { setTheme, startTheme, useThemeStore } from './theme';

const html = document.documentElement;
const computer = (dark: boolean) => { window.matchMedia = vi.fn(() => ({ matches: dark, addEventListener: vi.fn() })) as never; };
const now = () => { const s = useThemeStore.getState(); return s.chosen ?? s.system; };

describe('light / dark', () => {
  beforeEach(() => { localStorage.clear(); delete html.dataset.theme; computer(false); delete (window as { billingDesktop?: unknown }).billingDesktop; });

  it('follows the computer until a choice is made', () => {
    computer(true);
    startTheme();
    expect(html.dataset.theme).toBeUndefined();
    expect(now()).toBe('dark');
  });

  it('keeps the choice for the next visit, over the computer’s setting', () => {
    computer(true);
    startTheme();
    setTheme('light');
    expect(html.dataset.theme).toBe('light');
    delete html.dataset.theme;
    startTheme();
    expect(html.dataset.theme).toBe('light');
    expect(now()).toBe('light');
  });

  it('follows a change made in another tab, and ignores an unknown value', () => {
    startTheme();
    window.dispatchEvent(new StorageEvent('storage', { key: 'erp-theme', newValue: 'dark' }));
    expect(html.dataset.theme).toBe('dark');
    window.dispatchEvent(new StorageEvent('storage', { key: 'erp-theme', newValue: 'pink' }));
    expect(html.dataset.theme).toBeUndefined();
  });

  it('tells the Windows app', () => {
    const tell = vi.fn(() => Promise.resolve());
    (window as { billingDesktop?: unknown }).billingDesktop = { setTheme: tell };
    setTheme('dark');
    expect(tell).toHaveBeenCalledWith('dark');
  });
});

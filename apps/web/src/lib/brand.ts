/** The app's name, from packages/shared/src/brand.ts (filled in by the brand plugin in vite.config.ts). */
declare const __APP_NAME__: string;

export const APP_NAME: string = __APP_NAME__;
/** the letter in the logo */
export const APP_LETTER = APP_NAME.charAt(0).toUpperCase();

/** The app's version, from apps/desktop/package.json: the number each release is made with (vite.config.ts). */
declare const __APP_VERSION__: string;
export const APP_VERSION: string = __APP_VERSION__;

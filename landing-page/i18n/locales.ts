export const LOCALES = ["pt", "en"] as const;
export type Locale = (typeof LOCALES)[number];

/** Written into <html lang>, and each language's own name for the switch. */
export const HTML_LANG: Record<Locale, string> = { pt: "pt-BR", en: "en" };
export const LANGUAGE_NAME: Record<Locale, string> = { pt: "Português", en: "English" };

/** Where the browser remembers the language chosen in the switch. */
export const STORAGE_KEY = "locale";

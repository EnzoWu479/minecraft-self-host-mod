"use client";

import { useLocale, useTranslations } from "next-intl";
import { HTML_LANG, LANGUAGE_NAME, LOCALES, STORAGE_KEY, type Locale } from "@/i18n/locales";

function remember(locale: Locale) {
  try {
    localStorage.setItem(STORAGE_KEY, locale);
  } catch {
    // Storage is blocked: the link still works, the choice is just not remembered.
  }
}

export function LanguageSwitch() {
  const t = useTranslations("LanguageSwitch");
  const current = useLocale();
  return (
    <div className="languages" role="group" aria-label={t("label")}>
      {LOCALES.map((locale) => (
        <a
          key={locale}
          href={`../${locale}/`}
          lang={HTML_LANG[locale]}
          hrefLang={HTML_LANG[locale]}
          aria-current={locale === current ? "true" : undefined}
          onClick={() => remember(locale)}
        >
          {LANGUAGE_NAME[locale]}
        </a>
      ))}
    </div>
  );
}

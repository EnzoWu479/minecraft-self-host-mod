import { hasLocale } from "next-intl";
import { getRequestConfig } from "next-intl/server";
import { LOCALES } from "./locales";

export default getRequestConfig(async ({ requestLocale }) => {
  const requested = await requestLocale;
  const locale = hasLocale(LOCALES, requested) ? requested : "en";
  return { locale, messages: (await import(`../messages/${locale}.json`)).default, timeZone: "America/Sao_Paulo" };
});

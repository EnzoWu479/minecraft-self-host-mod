import type { Metadata } from "next";
import { hasLocale, NextIntlClientProvider } from "next-intl";
import { getMessages, getTranslations, setRequestLocale } from "next-intl/server";
import { Atkinson_Hyperlegible, Jersey_10 } from "next/font/google";
import { notFound } from "next/navigation";
import type { ReactNode } from "react";
import { HTML_LANG, LOCALES } from "@/i18n/locales";
import { SITE_URL } from "@/lib/releases";
import { textures } from "@/lib/textures";
import "../globals.css";

const pixel = Jersey_10({ subsets: ["latin"], weight: "400", variable: "--font-pixel" });
const text = Atkinson_Hyperlegible({ subsets: ["latin"], weight: ["400", "700"], variable: "--font-text" });

type Props = { children: ReactNode; params: Promise<{ locale: string }> };

export const dynamicParams = false;

export function generateStaticParams() {
  return LOCALES.map((locale) => ({ locale }));
}

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const { locale } = await params;
  if (!hasLocale(LOCALES, locale)) notFound();
  const t = await getTranslations({ locale, namespace: "Metadata" });
  return {
    title: t("title"),
    description: t("description"),
    alternates: {
      canonical: `${SITE_URL}/${locale}/`,
      languages: { "x-default": `${SITE_URL}/`, ...Object.fromEntries(LOCALES.map((l) => [HTML_LANG[l], `${SITE_URL}/${l}/`])) },
    },
  };
}

export default async function RootLayout({ children, params }: Props) {
  const { locale } = await params;
  if (!hasLocale(LOCALES, locale)) notFound();
  setRequestLocale(locale);
  // Only what the client components use; the rest of the page is already rendered.
  const { Demo, LanguageSwitch, Releases } = await getMessages();

  return (
    <html lang={HTML_LANG[locale]} className={`${pixel.variable} ${text.variable}`} style={textures}>
      <body>
        <NextIntlClientProvider messages={{ Demo, LanguageSwitch, Releases }}>{children}</NextIntlClientProvider>
      </body>
    </html>
  );
}

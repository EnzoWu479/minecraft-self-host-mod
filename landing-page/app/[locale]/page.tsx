import { hasLocale } from "next-intl";
import { getTranslations, setRequestLocale } from "next-intl/server";
import { notFound } from "next/navigation";
import type { ReactNode } from "react";
import { Demo } from "@/components/Demo";
import { LanguageSwitch } from "@/components/LanguageSwitch";
import { Releases } from "@/components/Releases";
import { LOCALES } from "@/i18n/locales";
import { fetchReleases, REPO_URL } from "@/lib/releases";

const link = (href: string) =>
  function Link(chunks: ReactNode) {
    return <a href={href}>{chunks}</a>;
  };
const b = (chunks: ReactNode) => <b>{chunks}</b>;

export default async function Page({ params }: { params: Promise<{ locale: string }> }) {
  const { locale } = await params;
  if (!hasLocale(LOCALES, locale)) notFound();
  setRequestLocale(locale);
  const t = await getTranslations("Page");

  // GitHub being down must not break the build: the browser asks again anyway.
  const releases = await fetchReleases(process.env.GITHUB_TOKEN).catch((error) => {
    console.warn("Releases não carregadas no build:", error);
    return [];
  });

  return (
    <>
      <header className="sky">
        <div className="wrap topbar">
          <nav aria-label={t("nav.label")}>
            <a href="#como-funciona">{t("nav.how")}</a>
            <a href="#baixar">{t("nav.download")}</a>
            <a href="#instalar">{t("nav.install")}</a>
            <a href="#ajuda">{t("nav.help")}</a>
          </nav>
          <LanguageSwitch />
        </div>
        <div className="wrap hero">
          <div className="menu">
            <div className="logo">
              <h1>Self-Host Worlds</h1>
              <p className="splash">{t("hero.splash")}</p>
            </div>
            <p className="lead">{t("hero.lead")}</p>
            <a className="mc-button" href="#baixar">
              {t("hero.download")}
            </a>
            <a className="mc-button" href="#instalar">
              {t("hero.install")}
            </a>
          </div>
          <Demo />
        </div>
      </header>

      <main>
        <section className="ground dirt" id="como-funciona">
          <div className="wrap">
            <h2>{t("how.title")}</h2>
            <p className="intro">{t("how.intro")}</p>
            <div className="cases">
              {(["free", "online", "busy"] as const).map((key) => (
                <div className="panel" key={key}>
                  <h3>{t(`how.${key}.title`)}</h3>
                  <p>{t(`how.${key}.text`)}</p>
                </div>
              ))}
            </div>
            <p className="after">{t("how.after")}</p>
          </div>
        </section>

        <section className="ground stone" id="baixar">
          <div className="wrap">
            <h2>{t("download.title")}</h2>
            <p className="intro">{t("download.intro")}</p>
            <Releases initial={releases} />
          </div>
        </section>

        <section className="ground stone" id="instalar">
          <div className="wrap">
            <h2>{t("install.title")}</h2>
            <p className="intro">{t("install.intro")}</p>
            <ol className="panel steps">
              <li>
                <h3>{t("install.fabric.title")}</h3>
                <p>{t.rich("install.fabric.text", { installer: link("https://fabricmc.net/use/installer/") })}</p>
              </li>
              <li>
                <h3>{t("install.mods.title")}</h3>
                <p>{t.rich("install.mods.text", { api: link("https://modrinth.com/mod/fabric-api"), jar: link("#baixar") })}</p>
              </li>
              <li>
                <h3>{t("install.radmin.title")}</h3>
                <p>{t.rich("install.radmin.text", { radmin: link("https://www.radmin-vpn.com/") })}</p>
              </li>
              <li>
                <h3>{t("install.firewall.title")}</h3>
                <p>{t("install.firewall.text")}</p>
              </li>
            </ol>

            <h2 className="second">{t("enter.title")}</h2>
            <p className="intro">{t("enter.intro")}</p>
            <div className="paths">
              <div className="panel">
                <h3>{t("enter.invited.title")}</h3>
                <ol>
                  {([1, 2, 3, 4] as const).map((step) => (
                    <li key={step}>{t(`enter.invited.step${step}`)}</li>
                  ))}
                </ol>
                <p>{t("enter.invited.note")}</p>
              </div>
              <div className="panel">
                <h3>{t("enter.sharing.title")}</h3>
                <ol>
                  {([1, 2, 3, 4] as const).map((step) => (
                    <li key={step}>{t(`enter.sharing.step${step}`)}</li>
                  ))}
                </ol>
              </div>
            </div>
            <details className="fold">
              <summary className="mc-button">{t("credential.title")}</summary>
              <div className="panel">
                <ol>
                  {([1, 2, 3, 4, 5, 6] as const).map((step) => (
                    <li key={step}>{t.rich(`credential.step${step}`, { b, console: link("https://console.cloud.google.com") })}</li>
                  ))}
                </ol>
                <p>{t.rich("credential.note", { b })}</p>
              </div>
            </details>
          </div>
        </section>

        <section className="ground slate" id="ajuda">
          <div className="wrap">
            <h2>{t("help.title")}</h2>
            <div className="questions">
              {(["crash", "conflict", "backup", "version"] as const).map((key) => (
                <details className="fold" key={key}>
                  <summary className="mc-button">{t(`help.${key}.title`)}</summary>
                  <p className="panel">{t(`help.${key}.text`)}</p>
                </details>
              ))}
            </div>

            <div className="tooltip">
              <h3>{t("warning.title")}</h3>
              <ul>
                <li>{t("warning.names")}</li>
                <li>{t("warning.drive")}</li>
                <li>
                  {t.rich("warning.login", {
                    path: () => <code>{"%USERPROFILE%\\.selfhost-worlds\\config.json"}</code>,
                  })}
                </li>
              </ul>
            </div>
          </div>
        </section>
      </main>

      <footer className="ground bedrock">
        <div className="wrap">
          <p>
            <a href={REPO_URL}>{t("footer.code")}</a>
            <a href={`${REPO_URL}/issues`}>{t("footer.issues")}</a>
          </p>
          <p>{t("footer.legal")}</p>
        </div>
      </footer>
    </>
  );
}

import { LANGUAGE_NAME, LOCALES, STORAGE_KEY } from "@/i18n/locales";

// Links are relative, so they also work under the GitHub Pages base path.
const GO = `
var saved;
try { saved = localStorage.getItem("${STORAGE_KEY}"); } catch (e) {}
var locale = ${JSON.stringify(LOCALES)}.includes(saved) ? saved : /^pt\\b/i.test(navigator.language) ? "pt" : "en";
location.replace(locale + "/" + location.hash);
`;

/** The site has no server to pick the language, so this page does it in the browser. */
export default function Page() {
  return (
    <main>
      <script dangerouslySetInnerHTML={{ __html: GO }} />
      <h1>Self-Host Worlds</h1>
      <ul>
        {LOCALES.map((locale) => (
          <li key={locale}>
            <a href={`${locale}/`}>{LANGUAGE_NAME[locale]}</a>
          </li>
        ))}
      </ul>
    </main>
  );
}

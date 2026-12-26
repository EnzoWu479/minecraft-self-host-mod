import type messages from "../messages/pt.json";
import type { Locale } from "./locales";

// Makes TypeScript reject unknown message keys.
declare module "next-intl" {
  interface AppConfig {
    Locale: Locale;
    Messages: typeof messages;
  }
}

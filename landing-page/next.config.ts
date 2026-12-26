import type { NextConfig } from "next";
import createNextIntlPlugin from "next-intl/plugin";

const config: NextConfig = {
  output: "export",
  // Next also writes an en/ folder next to en.html, and GitHub Pages would serve the folder. This puts index.html inside it.
  trailingSlash: true,
  // GitHub Pages serves the site under /<repository>; the workflow fills this in.
  basePath: process.env.BASE_PATH || undefined,
  turbopack: { root: __dirname },
};

export default createNextIntlPlugin("./i18n/request.ts")(config);

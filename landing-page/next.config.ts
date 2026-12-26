import type { NextConfig } from "next";

const config: NextConfig = {
  output: "export",
  // GitHub Pages serves the site under /<repository>; the workflow fills this in.
  basePath: process.env.BASE_PATH || undefined,
  turbopack: { root: __dirname },
};

export default config;

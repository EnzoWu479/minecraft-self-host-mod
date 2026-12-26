/** Original 16x16 block textures, drawn by code and exposed as CSS variables. */

function random(seed: number) {
  return () => {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    return seed / 2 ** 32;
  };
}

function toUrl(pixels: string[][]) {
  const paths = new Map<string, string>();
  pixels.forEach((row, y) =>
    row.forEach((color, x) => paths.set(color, `${paths.get(color) ?? ""}M${x} ${y}h1v1h-1z`)),
  );
  const body = [...paths].map(([color, d]) => `<path fill="${color}" d="${d}"/>`).join("");
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 16 16" shape-rendering="crispEdges">${body}</svg>`;
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`;
}

/** Noise with short horizontal runs, which reads as rock or soil instead of static. */
function noise(seed: number, colors: string[], run: number) {
  const next = random(seed);
  return Array.from({ length: 16 }, () => {
    const row: string[] = [];
    while (row.length < 16) {
      const color = colors[Math.floor(next() * colors.length)];
      for (let n = 1 + Math.floor(next() * run); n > 0 && row.length < 16; n--) row.push(color);
    }
    return row;
  });
}

const DIRT = ["#79553a", "#866043", "#866043", "#6a4a32", "#916a4b", "#5b3f2b"];
const GRASS = ["#5f9f3c", "#6cb045", "#6cb045", "#558f35", "#79bf50"];

function grassSide() {
  const next = random(41);
  const dirt = noise(7, DIRT, 2);
  const grass = noise(12, GRASS, 2);
  const depth = Array.from({ length: 16 }, () => 3 + Math.floor(next() * 4));
  return dirt.map((row, y) => row.map((color, x) => (y < depth[x] ? grass[y][x] : color)));
}

export const textures = {
  "--tex-grass": toUrl(grassSide()),
  "--tex-dirt": toUrl(noise(7, DIRT, 2)),
  "--tex-stone": toUrl(noise(23, ["#7d7d7d", "#747474", "#7d7d7d", "#858585", "#6b6b6b"], 5)),
  "--tex-slate": toUrl(noise(31, ["#4a4a50", "#424247", "#4a4a50", "#535359", "#3a3a3f"], 6)),
  "--tex-bedrock": toUrl(noise(57, ["#3b3b3b", "#565656", "#1f1f1f", "#7a7a7a", "#2c2c2c", "#4a4a4a"], 3)),
} as Record<string, string>;

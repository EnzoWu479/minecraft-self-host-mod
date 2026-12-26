/** The shared world: a small isometric island that gains a building each time someone plays. */

export const LAST_STAGE = 4;

type Kind = "grass" | "dirt" | "stone" | "water" | "trunk" | "leaf" | "plank" | "door" | "glass" | "roof" | "wheat" | "brick" | "lamp";
type Block = { x: number; y: number; z: number; kind: Kind; stage: number };

// Top, left and right face.
const COLORS: Record<Kind, [string, string, string]> = {
  grass: ["#6cb045", "#6a4a32", "#866043"],
  dirt: ["#866043", "#6a4a32", "#7d593e"],
  stone: ["#8a8a8a", "#636363", "#777777"],
  water: ["#3f76e4", "#2f5cb8", "#3768cc"],
  trunk: ["#a5824c", "#4f3b20", "#664d2b"],
  leaf: ["#3f8a2b", "#2a621c", "#347524"],
  plank: ["#b8945f", "#8a6c40", "#a3814e"],
  door: ["#6b4a26", "#4c3318", "#5d401f"],
  glass: ["#cfeffc", "#8cc7de", "#aadcef"],
  roof: ["#b5443a", "#802c25", "#9b382f"],
  wheat: ["#e0bd3e", "#6a4a32", "#866043"],
  brick: ["#a3a3a3", "#6f6f6f", "#898989"],
  lamp: ["#fff3a8", "#f2b632", "#ffd24d"],
};

const SIZE = 8;
const W = 14;
const H = 7;
const Z = 15;

function build(): Block[] {
  const blocks = new Map<string, Block>();
  const put = (x: number, y: number, z: number, kind: Kind, stage = 0) => blocks.set(`${x},${y},${z}`, { x, y, z, kind, stage });
  const square = (cx: number, cy: number, r: number, fn: (x: number, y: number) => void) => {
    for (let x = cx - r; x <= cx + r; x++) for (let y = cy - r; y <= cy + r; y++) fn(x, y);
  };

  for (let x = 0; x < SIZE; x++) {
    for (let y = 0; y < SIZE; y++) {
      const edge = Math.hypot(x - 3.5, y - 3.5);
      if (edge > 4.6) continue;
      put(x, y, 0, "grass");
      if (edge < 4.4) put(x, y, -1, "dirt");
      if (edge < 3.4) put(x, y, -2, "stone");
      if (edge < 2.2) put(x, y, -3, "stone");
      if (edge < 1) put(x, y, -4, "stone");
      if (Math.hypot(x - 1, y - 1) < 1.5) put(x, y, 1, "grass");
    }
  }
  [[2, 6], [3, 6], [3, 7], [2, 7]].forEach(([x, y]) => put(x, y, 0, "water"));

  // Tree
  for (let z = 1; z <= 3; z++) put(1, 4, z, "trunk");
  square(1, 4, 1, (x, y) => {
    put(x, y, 4, "leaf");
    if (x === 1 || y === 4) put(x, y, 5, "leaf");
  });

  // 1: walls, 2: roof, 3: field, 4: tower
  square(5, 3, 1, (x, y) => {
    put(x, y, 1, "plank", 1);
    put(x, y, 2, "plank", 1);
    put(x, y, 3, "roof", 2);
  });
  put(5, 4, 1, "door", 1);
  put(6, 3, 2, "glass", 1);
  put(5, 3, 4, "roof", 2);
  [[4, 6], [5, 6], [6, 6], [4, 7], [5, 7]].forEach(([x, y]) => put(x, y, 0, "wheat", 3));
  for (let z = 2; z <= 6; z++) put(1, 1, z, "brick", 4);
  put(1, 1, 7, "lamp", 4);

  return [...blocks.values()].sort((a, b) => a.x + a.y + a.z - (b.x + b.y + b.z));
}

const BLOCKS = build();

export function Island({ stage }: { stage: number }) {
  // Fields replace ground that exists from the start, so show grass there until then.
  const shown = BLOCKS.flatMap((b) => (b.stage <= stage ? [b] : b.kind === "wheat" ? [{ ...b, kind: "grass" as Kind, stage: 0 }] : []));
  const solid = new Set(shown.map((b) => `${b.x},${b.y},${b.z}`));
  const has = (x: number, y: number, z: number) => solid.has(`${x},${y},${z}`);

  return (
    <svg viewBox="-116 -112 232 306" shapeRendering="crispEdges" aria-hidden="true">
      {shown.map(({ x, y, z, kind, stage: s }) => {
        const top = !has(x, y, z + 1);
        const left = !has(x, y + 1, z);
        const right = !has(x + 1, y, z);
        if (!top && !left && !right) return null;
        const [t, l, r] = COLORS[kind];
        const px = (x - y) * W;
        const py = (x + y) * H - z * Z;
        const light = (x * 7 + y * 13 + z * 5) % 3 === 0;
        return (
          <g key={`${x},${y},${z},${kind}`} className={s > 0 && s === stage ? "block-new" : undefined}>
            {top && <path d={`M${px} ${py}l${W} ${H}l${-W} ${H}l${-W} ${-H}z`} fill={t} />}
            {top && light && <path d={`M${px} ${py}l${W} ${H}l${-W} ${H}l${-W} ${-H}z`} fill="#fff" opacity=".1" />}
            {left && <path d={`M${px - W} ${py + H}l${W} ${H}v${Z}l${-W} ${-H}z`} fill={l} />}
            {right && <path d={`M${px + W} ${py + H}l${-W} ${H}v${Z}l${W} ${-H}z`} fill={r} />}
            {kind === "grass" && left && <path d={`M${px - W} ${py + H}l${W} ${H}v4l${-W} ${-H}z`} fill="#4c8230" />}
            {kind === "grass" && right && <path d={`M${px + W} ${py + H}l${-W} ${H}v4l${W} ${-H}z`} fill="#5a9839" />}
          </g>
        );
      })}
    </svg>
  );
}

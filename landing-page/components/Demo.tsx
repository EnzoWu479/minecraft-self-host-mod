"use client";

import { useEffect, useReducer } from "react";
import { Island, LAST_STAGE } from "./Island";

const PLAYERS = [
  { name: "Ana", hair: "#7a3b1d", skin: "#e9b48c", shirt: "#c2443a" },
  { name: "Léo", hair: "#1f1a17", skin: "#8d5a3b", shirt: "#e0a92e" },
  { name: "Bia", hair: "#e2b84a", skin: "#f1c9a5", shirt: "#3f76e4" },
];

type Place = "out" | "waiting" | "playing";
type State = { phase: "free" | "opening" | "online" | "saving"; host: number; places: Place[]; version: number; stage: number };
type Action = { type: "play" | "leave"; player: number } | { type: "next" } | { type: "build" };

const START: State = { phase: "free", host: -1, places: ["out", "out", "out"], version: 12, stage: 0 };

/** Same rules as the mod: join whoever is playing, wait for whoever is opening or saving, otherwise host. */
function reduce(state: State, action: Action): State {
  const places = [...state.places];
  switch (action.type) {
    case "play":
      if (state.phase === "free") {
        places[action.player] = "waiting";
        return { ...state, phase: "opening", host: action.player, places };
      }
      places[action.player] = state.phase === "online" ? "playing" : "waiting";
      return { ...state, places };
    case "leave":
      if (state.phase === "online" && action.player === state.host) {
        return { ...state, phase: "saving", places: ["out", "out", "out"] };
      }
      places[action.player] = "out";
      return { ...state, places };
    case "build":
      return { ...state, stage: state.stage % LAST_STAGE + 1 };
    case "next": {
      if (state.phase === "opening") {
        return { ...state, phase: "online", places: places.map((p) => (p === "waiting" ? "playing" : p)) };
      }
      const host = places.indexOf("waiting");
      return { ...state, version: state.version + 1, host, phase: host < 0 ? "free" : "opening" };
    }
  }
}

function status({ phase, host }: State): [string, string] {
  const name = PLAYERS[host]?.name;
  switch (phase) {
    case "free":
      return ["Ninguém jogando", "#ffffff"];
    case "opening":
      return [`${name} está abrindo o mundo…`, "#ffff55"];
    case "online":
      return [`${name} está jogando`, "#55ff55"];
    case "saving":
      return [`${name} está salvando o mundo…`, "#ffff55"];
  }
}

function Face({ hair, skin, shirt }: { hair: string; skin: string; shirt: string }) {
  return (
    <svg className="face" viewBox="0 0 8 9" shapeRendering="crispEdges" aria-hidden="true">
      <path fill={skin} d="M0 0h8v8H0z" />
      <path fill={hair} d="M0 0h8v2H7v1H6V2H2v1H1v2H0z" />
      <path fill="#fff" d="M1 4h1v1H1zM6 4h1v1H6z" />
      <path fill="#3a2a5c" d="M2 4h1v1H2zM5 4h1v1H5z" />
      <path fill="#00000040" d="M3 5h2v1H3zM2 6h4v1H2z" />
      <path fill={shirt} d="M0 8h8v1H0z" />
    </svg>
  );
}

export function Demo() {
  const [state, dispatch] = useReducer(reduce, START);
  const { phase, host, places, version, stage } = state;

  useEffect(() => {
    if (phase === "free") return;
    const timer = setTimeout(() => dispatch({ type: phase === "online" ? "build" : "next" }), phase === "online" ? 900 : 1700);
    return () => clearTimeout(timer);
  }, [phase, host]);

  const [text, color] = status(state);
  const position = phase === "free" ? "on-drive" : `player-${host}`;

  return (
    <section className="demo" aria-label="Demonstração do mod">
      <div className="stage">
        <div className="drive">
          <strong>Google Drive</strong>
          <span>mundo-{String(version).padStart(5, "0")}.zip</span>
        </div>
        <div className={`island ${position}`}>
          <Island stage={stage} />
        </div>
      </div>

      <div className="players">
        {PLAYERS.map((player, i) => {
          const isHost = i === host && phase !== "free";
          const place = places[i];
          const busy = isHost && phase !== "online";
          const label = isHost
            ? { opening: "Abrindo", online: "Hospedando", saving: "Salvando", free: "" }[phase]
            : { out: "Fora do jogo", waiting: "Esperando", playing: `No jogo de ${PLAYERS[host]?.name}` }[place];
          const leaving = place !== "out" && !busy;
          return (
            <div key={player.name} className={`player ${place === "playing" ? "is-in" : ""}`}>
              <Face {...player} />
              <strong>{player.name}</strong>
              <span>{label}</span>
              <button
                type="button"
                className="mc-button"
                aria-disabled={busy}
                aria-label={`${leaving ? "Sair" : "Jogar"} como ${player.name}`}
                onClick={() => !busy && dispatch({ type: leaving ? "leave" : "play", player: i })}
              >
                {leaving ? "Sair" : "Jogar"}
              </button>
            </div>
          );
        })}
      </div>
      <p className="status" role="status" style={{ color }}>
        {text}
      </p>
      <p className="hint">Teste aqui: clique em Jogar com um dos amigos, entre com outro e depois saia.</p>
    </section>
  );
}

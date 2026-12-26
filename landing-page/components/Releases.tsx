"use client";

import { useEffect, useState } from "react";
import { fetchReleases, REPO_URL, type ModFile, type Release } from "@/lib/releases";

// Jars that also run on a later patch of the game.
const ALSO_RUNS: Record<string, string> = { "26.4": "26.4 e 26.4.1" };

const day = new Intl.DateTimeFormat("pt-BR", { dateStyle: "long", timeZone: "America/Sao_Paulo" });

function Files({ files }: { files: ModFile[] }) {
  return (
    <ul className="files">
      {files.map((file) => (
        <li key={file.name}>
          <span className="cube" aria-hidden="true" />
          <div>
            <strong>{file.minecraft ? `Minecraft ${ALSO_RUNS[file.minecraft] ?? file.minecraft}` : file.name}</strong>
            <span>
              {file.name} ({Math.ceil(file.size / 1024)} KB)
            </span>
          </div>
          <a className="mc-button" href={file.url} aria-label={`Baixar ${file.name}`}>
            Baixar
          </a>
        </li>
      ))}
    </ul>
  );
}

/** Starts with the releases known at build time, then refreshes so new ones show up without a redeploy. */
export function Releases({ initial }: { initial: Release[] }) {
  const [releases, setReleases] = useState(initial);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    fetchReleases().then(setReleases, () => setFailed(true));
  }, []);

  const latest = releases.find((r) => !r.prerelease) ?? releases[0];
  if (!latest) {
    return (
      <div className="list">
        <p className="empty">
          {failed ? "Não foi possível carregar as versões agora. " : "Carregando as versões… "}
          <a href={`${REPO_URL}/releases`}>Ver downloads no GitHub</a>
        </p>
      </div>
    );
  }

  const others = releases.filter((r) => r !== latest);
  return (
    <>
      <div className="list">
        <div className="list-head">
          <h3>{latest.name}</h3>
          <p>
            {latest.date && `Publicada em ${day.format(new Date(latest.date))}. `}
            <a href={latest.url}>Ver o que mudou</a>
          </p>
        </div>
        <Files files={latest.files} />
      </div>
      {others.length > 0 && (
        <details className="fold">
          <summary className="mc-button">Outras versões do mod</summary>
          {others.map((release) => (
            <div className="list" key={release.id}>
              <div className="list-head">
                <h3>
                  {release.name}
                  {release.prerelease && " (teste)"}
                </h3>
                <p>
                  {release.date && `Publicada em ${day.format(new Date(release.date))}. `}
                  <a href={release.url}>Ver o que mudou</a>
                </p>
              </div>
              <Files files={release.files} />
            </div>
          ))}
        </details>
      )}
    </>
  );
}

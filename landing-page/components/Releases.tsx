"use client";

import { useFormatter, useTranslations } from "next-intl";
import { useEffect, useState } from "react";
import { fetchReleases, REPO_URL, type ModFile, type Release } from "@/lib/releases";

// Jars that also run on a later patch of the game.
const ALSO_RUNS: Record<string, string[]> = { "26.4": ["26.4.1"] };

function Files({ files }: { files: ModFile[] }) {
  const t = useTranslations("Releases");
  const format = useFormatter();
  return (
    <ul className="files">
      {files.map((file) => (
        <li key={file.name}>
          <span className="cube" aria-hidden="true" />
          <div>
            <strong>{file.minecraft ? `Minecraft ${format.list([file.minecraft, ...(ALSO_RUNS[file.minecraft] ?? [])])}` : file.name}</strong>
            <span>
              {file.name} ({Math.ceil(file.size / 1024)} KB)
            </span>
          </div>
          <a className="mc-button" href={file.url} aria-label={t("downloadFile", { file: file.name })}>
            {t("download")}
          </a>
        </li>
      ))}
    </ul>
  );
}

/** Starts with the releases known at build time, then refreshes so new ones show up without a redeploy. */
export function Releases({ initial }: { initial: Release[] }) {
  const t = useTranslations("Releases");
  const format = useFormatter();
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
          {t(failed ? "failed" : "loading")}{" "}
          <a href={`${REPO_URL}/releases`}>{t("github")}</a>
        </p>
      </div>
    );
  }

  const published = (date: string) => t("published", { date: format.dateTime(new Date(date), { dateStyle: "long" }) });
  const others = releases.filter((r) => r !== latest);
  return (
    <>
      <div className="list">
        <div className="list-head">
          <h3>{latest.name}</h3>
          <p>
            {latest.date && `${published(latest.date)} `}
            <a href={latest.url}>{t("changes")}</a>
          </p>
        </div>
        <Files files={latest.files} />
      </div>
      {others.length > 0 && (
        <details className="fold">
          <summary className="mc-button">{t("others")}</summary>
          {others.map((release) => (
            <div className="list" key={release.id}>
              <div className="list-head">
                <h3>{release.prerelease ? t("prerelease", { name: release.name }) : release.name}</h3>
                <p>
                  {release.date && `${published(release.date)} `}
                  <a href={release.url}>{t("changes")}</a>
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

export const REPO = "EnzoWu479/minecraft-self-host-mod";
export const REPO_URL = `https://github.com/${REPO}`;
export const SITE_URL = "https://enzowu479.github.io/minecraft-self-host-mod";

export type ModFile = { minecraft: string; name: string; url: string; size: number };
export type Release = { id: number; name: string; tag: string; url: string; date: string; prerelease: boolean; files: ModFile[] };

type ApiRelease = {
  id: number;
  name: string | null;
  tag_name: string;
  html_url: string;
  published_at: string | null;
  draft: boolean;
  prerelease: boolean;
  assets: { name: string; browser_download_url: string; size: number }[];
};

/** Newest first. Runs both at build time and in the browser; the token is only for the build. */
export async function fetchReleases(token?: string): Promise<Release[]> {
  const response = await fetch(`https://api.github.com/repos/${REPO}/releases?per_page=30`, {
    headers: { Accept: "application/vnd.github+json", ...(token && { Authorization: `Bearer ${token}` }) },
  });
  if (!response.ok) throw new Error(`GitHub respondeu ${response.status}`);
  const releases: ApiRelease[] = await response.json();

  return releases
    .filter((r) => !r.draft)
    .map((r) => ({
      id: r.id,
      name: r.name || r.tag_name,
      tag: r.tag_name,
      url: r.html_url,
      date: r.published_at ?? "",
      prerelease: r.prerelease,
      files: r.assets
        .filter((a) => a.name.endsWith(".jar"))
        .map((a) => ({
          // scripts/release.ps1 names the jars selfhost-worlds-<mod>+<minecraft>.jar
          minecraft: a.name.match(/\+(.+)\.jar$/)?.[1] ?? "",
          name: a.name,
          url: a.browser_download_url,
          size: a.size,
        }))
        .sort((a, b) => b.minecraft.localeCompare(a.minecraft, "en", { numeric: true })),
    }))
    .filter((r) => r.files.length > 0);
}

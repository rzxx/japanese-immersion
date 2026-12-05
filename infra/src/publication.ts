type QueuedEdition = { date: string; revision: number; document: string };
type Archive = { latest: string | null; editions: Record<string, string> };
type Asset = { hash: string; size: number };
type Manifest = Record<string, Asset>;
type PublicationState = { archive: string; manifest: string };

export type Publication = {
  manifest: Manifest;
  read: (path: string) => Promise<string>;
};

const archivePath = "/archive.json";
const editionPath = /^\/editions\/(\d{4}-\d{2}-\d{2})\.r(\d+)\.json$/;
const dueCondition = "queued.published = 0 AND queued.release_at <= ?";
const correctionCondition = `${dueCondition} AND queued.date = ? AND queued.revision > (
  SELECT MAX(live.revision) FROM editions AS live WHERE live.date = queued.date AND live.published = 1
)`;

export async function assetFingerprint(document: string): Promise<Asset> {
  const bytes = new TextEncoder().encode(document);
  const digest = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(bytes.toBase64() + "json"),
  );
  const hash = Array.from(new Uint8Array(digest).subarray(0, 16), (byte) =>
    byte.toString(16).padStart(2, "0"),
  ).join("");
  return { hash, size: bytes.length };
}

export async function publishDue(
  db: D1Database,
  through: number,
  deploy: (publication: Publication) => Promise<void>,
  { correctionDate }: { correctionDate?: string } = {},
): Promise<number> {
  const condition = correctionDate === undefined ? dueCondition : correctionCondition;
  const bindings = correctionDate === undefined ? [through] : [through, correctionDate];
  const lease = crypto.randomUUID();
  const now = Math.floor(Date.now() / 1000);
  const state = await db
    .prepare(
      `UPDATE publication_state SET lease = ?, lease_until = ?
     WHERE id = 1 AND lease_until <= ? AND EXISTS (SELECT 1 FROM editions AS queued WHERE ${condition})
     RETURNING archive, manifest`,
    )
    .bind(lease, now + 1200, now, ...bindings)
    .first<PublicationState>();
  if (!state) return 0;

  try {
    const { results: due } = await db
      .prepare(
        `SELECT date, revision, document FROM editions AS queued WHERE ${condition}
       ORDER BY date, revision`,
      )
      .bind(...bindings)
      .all<QueuedEdition>();
    const archive: Archive = JSON.parse(state.archive);
    const manifest: Manifest = JSON.parse(state.manifest);
    const newFiles = new Map<string, string>();
    for (const { date, revision, document } of due) {
      const path = `/editions/${date}.r${revision}.json`;
      newFiles.set(path, document);
      manifest[path] = await assetFingerprint(document);
      const previousPath = archive.editions[date];
      const previousRevision = previousPath ? Number(editionPath.exec(previousPath)?.[2]) : 0;
      if (revision > previousRevision) archive.editions[date] = path;
      if (archive.latest === null || date > archive.latest) archive.latest = date;
    }

    const archiveJson = JSON.stringify(archive);
    newFiles.set(archivePath, archiveJson);
    manifest[archivePath] = await assetFingerprint(archiveJson);
    await deploy({
      manifest,
      read: async (path) => {
        const fresh = newFiles.get(path);
        if (fresh !== undefined) return fresh;
        const match = editionPath.exec(path);
        if (!match) throw new Error(`Unknown asset path ${path}`);
        const document = await db
          .prepare(
            "SELECT document FROM editions WHERE date = ? AND revision = ? AND published = 1",
          )
          .bind(match[1], Number(match[2]))
          .first<string>("document");
        if (document === null) throw new Error(`Missing published asset ${path}`);
        return document;
      },
    });

    await db.batch([
      db
        .prepare(
          `UPDATE editions SET published = 1 WHERE (date, revision) IN (
           SELECT json_extract(value, '$.date'), json_extract(value, '$.revision') FROM json_each(?)
         ) AND EXISTS (SELECT 1 FROM publication_state WHERE id = 1 AND lease = ?)`,
        )
        .bind(JSON.stringify(due.map(({ date, revision }) => ({ date, revision }))), lease),
      db
        .prepare(
          "UPDATE publication_state SET archive = ?, manifest = ?, lease = NULL, lease_until = 0 WHERE id = 1 AND lease = ?",
        )
        .bind(archiveJson, JSON.stringify(manifest), lease),
    ]);
    return due.length;
  } catch (error) {
    await db
      .prepare(
        "UPDATE publication_state SET lease = NULL, lease_until = 0 WHERE id = 1 AND lease = ?",
      )
      .bind(lease)
      .run();
    throw error;
  }
}

import { spawnSync } from "node:child_process";
import { mkdtempSync, rmdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { readEditions } from "./validate-content.mjs";

const sqlString = (value) => `'${value.replaceAll("'", "''")}'`;
const { values: args } = parseArgs({
  options: {
    remote: { type: "boolean" },
    date: { type: "string" },
    "release-at": { type: "string" },
  },
});
const editions = readEditions().filter((edition) => !args.date || edition.date === args.date);
if (editions.length === 0) throw new Error("No matching edition file");
const release = args["release-at"];
if (
  release &&
  (!args.date || !/(Z|[+-]\d{2}:\d{2})$/i.test(release) || !Number.isFinite(Date.parse(release)))
) {
  throw new Error("Use --date with --release-at and include a timezone offset or Z");
}
const rows = editions.map((edition) => {
  const when = Math.floor(Date.parse(release ?? `${edition.date}T00:00:00Z`) / 1000);
  return `(${sqlString(edition.date)}, ${edition.revision}, ${sqlString(JSON.stringify(edition))}, ${when})`;
});
const directory = mkdtempSync(join(tmpdir(), "japanese-immersion-"));
const file = join(directory, "edition.sql");

try {
  writeFileSync(
    file,
    `INSERT INTO editions (date, revision, document, release_at) VALUES ${rows.join(",\n")}
      ON CONFLICT(date, revision) DO UPDATE SET document = NULL
      WHERE json(editions.document) <> json(excluded.document);`,
  );
  const wrangler = fileURLToPath(
    new URL("../node_modules/wrangler/bin/wrangler.js", import.meta.url),
  );
  const result = spawnSync(
    process.execPath,
    [
      wrangler,
      "d1",
      "execute",
      "DB",
      ...(args.remote ? ["--remote", "--config", ".env.publisher.jsonc"] : ["--local"]),
      "--file",
      file,
    ],
    { stdio: "inherit" },
  );
  if (result.error) throw result.error;
  process.exitCode = result.status ?? 1;
} finally {
  rmSync(file, { force: true });
  rmdirSync(directory);
}

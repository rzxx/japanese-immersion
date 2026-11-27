import { spawnSync } from "node:child_process";
import { mkdtempSync, rmdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { readEditions } from "./validate-content.mjs";

const sqlString = (value) => `'${value.replaceAll("'", "''")}'`;
const rows = readEditions().map(
  (edition) => `(${sqlString(edition.date)}, ${sqlString(JSON.stringify(edition))})`,
);
const directory = mkdtempSync(join(tmpdir(), "japanese-immersion-"));
const file = join(directory, "edition.sql");

try {
  writeFileSync(
    file,
    `INSERT INTO editions (date, document) VALUES ${rows.join(",\n")}
      ON CONFLICT(date) DO UPDATE SET document = excluded.document;`,
  );
  const wrangler = fileURLToPath(
    new URL("../node_modules/wrangler/bin/wrangler.js", import.meta.url),
  );
  const result = spawnSync(
    process.execPath,
    [wrangler, "d1", "execute", "editions", "--local", "--file", file],
    { stdio: "inherit" },
  );
  if (result.error) throw result.error;
  process.exitCode = result.status ?? 1;
} finally {
  rmSync(file, { force: true });
  rmdirSync(directory);
}

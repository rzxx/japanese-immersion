import { spawnSync } from "node:child_process";
import { mkdirSync, readdirSync, unlinkSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { assetHeaders } from "../src/static-assets.ts";

const local = process.argv[2] === "--local";
const output = new URL(local ? "../build/public-local/" : "../build/public/", import.meta.url);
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
    ...(local ? ["--local"] : ["--remote", "--config", ".env.publisher.jsonc"]),
    "--json",
    "--command",
    `SELECT date, revision, document FROM editions
   WHERE ${local ? "release_at <= unixepoch()" : "published = 1"} ORDER BY date, revision`,
  ],
  { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 },
);
if (result.error) throw result.error;
if (result.status !== 0) throw new Error(result.stderr || "Cannot read published editions");
const [query] = JSON.parse(result.stdout);
if (!query?.success || !Array.isArray(query.results))
  throw new Error("Cannot read published editions");

const archive = { latest: null, editions: {} };
const files = new Map();
for (const { date, revision, document } of query.results) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isSafeInteger(revision) || revision < 1)
    throw new Error("Invalid published edition identity");
  const path = `/editions/${date}.r${revision}.json`;
  files.set(path.slice(1), document);
  archive.editions[date] = path;
  archive.latest = date;
}
files.set("archive.json", JSON.stringify(archive));
files.set("_headers", assetHeaders);

const editions = new URL("editions/", output);
mkdirSync(editions, { recursive: true });
for (const entry of readdirSync(output, { withFileTypes: true })) {
  if (entry.name === "editions" && entry.isDirectory()) continue;
  if (!entry.isFile() || !files.has(entry.name))
    throw new Error(`Unexpected public file: ${entry.name}`);
}
const stale = [];
for (const entry of readdirSync(editions, { withFileTypes: true })) {
  if (!entry.isFile() || !/^\d{4}-\d{2}-\d{2}\.r[1-9]\d*\.json$/.test(entry.name))
    throw new Error(`Unexpected public edition: ${entry.name}`);
  if (!files.has(`editions/${entry.name}`)) stale.push(entry.name);
}
for (const [path, content] of files) writeFileSync(new URL(path, output), content);
for (const name of stale) unlinkSync(new URL(name, editions));

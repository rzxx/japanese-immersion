import assert from "node:assert/strict";
import { mkdirSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { publishDue } from "../src/publication.ts";
import { assetHeaders, deployAssets } from "../src/static-assets.ts";

const sample = JSON.parse(
  readFileSync(new URL("../test/fixtures/sample-edition.json", import.meta.url), "utf8"),
);
const olderDocument = JSON.stringify({ ...sample, date: "2026-11-26" });
const olderPath = `/editions/2026-11-26.r${JSON.parse(olderDocument).revision}.json`;

function setup() {
  const sqlite = new DatabaseSync(":memory:");
  const prepare = (sql, args = []) => {
    const statement = sqlite.prepare(sql);
    return {
      bind: (...values) => prepare(sql, values),
      first: async (column) => {
        const row = statement.get(...args);
        return (column ? row?.[column] : row) ?? null;
      },
      all: async () => ({ results: statement.all(...args) }),
      run: async () => statement.run(...args),
    };
  };
  const original = new URL("../migrations/0001_editions.sql", import.meta.url);
  const migration = new URL("../migrations/0002_publication.sql", import.meta.url);
  sqlite.exec(readFileSync(original, "utf8"));
  sqlite.prepare("INSERT INTO editions VALUES (?, ?)").run("2026-11-26", olderDocument);
  sqlite.exec(readFileSync(migration, "utf8"));
  const db = {
    prepare,
    batch: async (statements) => {
      sqlite.exec("BEGIN");
      try {
        const result = [];
        for (const statement of statements) result.push(await statement.run());
        sqlite.exec("COMMIT");
        return result;
      } catch (error) {
        sqlite.exec("ROLLBACK");
        throw error;
      }
    },
  };
  function queue(edition, through = edition.date + "T00:00:00Z") {
    sqlite
      .prepare("INSERT INTO editions (date, revision, document, release_at) VALUES (?, ?, ?, ?)")
      .run(edition.date, edition.revision, JSON.stringify(edition), Date.parse(through) / 1000);
  }
  return { db, sqlite, queue };
}

function cloudflare() {
  const files = new Map();
  let manifest,
    live = {},
    missing = [],
    fail = false;
  const ok = (result = {}) => Response.json({ success: true, result });
  const request = async (url, { method, headers, body }) => {
    assert.equal(new URL(url).host, "api.cloudflare.com");
    if (url.endsWith("/assets-upload-session")) {
      assert.equal(method, "POST");
      assert.equal(headers.get("Authorization"), "Bearer deploy-secret");
      manifest = JSON.parse(body).manifest;
      missing = Object.values(manifest)
        .map(({ hash }) => hash)
        .filter((hash) => !files.has(hash));
      return ok({
        jwt: missing.length === 0 ? "complete" : "upload",
        buckets: missing.length ? [missing] : [],
      });
    }
    if (url.endsWith("/assets/upload?base64=true")) {
      assert.equal(headers.get("Authorization"), "Bearer upload");
      for (const [hash, file] of body) {
        assert.ok(missing.includes(hash));
        assert.equal(file.type, "application/json");
        files.set(hash, Buffer.from(await file.text(), "base64").toString("utf8"));
      }
      return ok({ jwt: "complete" });
    }
    assert.ok(url.endsWith("/scripts/public"));
    assert.equal(method, "PUT");
    assert.equal(headers.get("Authorization"), "Bearer deploy-secret");
    const metadata = JSON.parse(body.get("metadata"));
    assert.equal(metadata.assets.jwt, "complete");
    assert.equal(metadata.assets.config._headers, assetHeaders);
    assert.equal(body.has("main.js"), false);
    if (fail) return Response.json({ success: false, errors: [{ code: 1 }] }, { status: 500 });
    live = Object.fromEntries(
      Object.entries(manifest).map(([path, { hash, size }]) => {
        const document = files.get(hash);
        assert.equal(Buffer.byteLength(document), size);
        return [path, document];
      }),
    );
    return ok();
  };
  return {
    deploy: (publication) =>
      deployAssets(
        {
          CLOUDFLARE_ACCOUNT_ID: "account",
          CLOUDFLARE_API_TOKEN: "deploy-secret",
          PUBLIC_WORKER: "public",
        },
        publication,
        request,
      ),
    get live() {
      return live;
    },
    get missing() {
      return missing;
    },
    fail(value) {
      fail = value;
    },
  };
}

const day = Date.parse("2026-11-27T00:00:00Z") / 1000;
const today = { ...sample, date: "2026-11-27" };
const todayPath = `/editions/${today.date}.r${today.revision}.json`;

function writePreview(name, live) {
  if (process.env.IMMERSION_PUBLIC_TEST !== "1") return;
  const dir = new URL(`../build/fixture/${name}/`, import.meta.url);
  mkdirSync(new URL("editions/", dir), { recursive: true });
  for (const file of readdirSync(new URL("editions/", dir))) {
    if (!("/editions/" + file in live)) throw new Error("Use a fresh fixture directory");
  }
  for (const [path, document] of Object.entries(live)) {
    writeFileSync(new URL(path.slice(1), dir), document);
  }
  writeFileSync(new URL("_headers", dir), assetHeaders);
}

test("publishes released days, then moves a corrected day to an immutable revision URL", async () => {
  const { db, queue } = setup();
  const target = cloudflare();
  queue(today);
  queue({ ...today, date: "2026-11-28" });
  assert.equal(await publishDue(db, day, target.deploy), 2);
  assert.equal(JSON.parse(target.live["/archive.json"]).latest, today.date);
  assert.deepEqual(Object.keys(target.live).sort(), ["/archive.json", olderPath, todayPath]);
  writePreview("initial", target.live);
  assert.equal(await publishDue(db, day, assert.fail), 0);

  const corrected = structuredClone(today);
  corrected.revision++;
  corrected.sentences[0].parts[0].lookup.meaning.en = "Drinking water.";
  queue(corrected, "2026-11-27T02:00:00Z");
  assert.equal(await publishDue(db, day + 3600, assert.fail), 0);
  assert.equal(await publishDue(db, day + 2 * 3600, target.deploy), 1);
  const path = JSON.parse(target.live["/archive.json"]).editions[today.date];
  assert.equal(path, `/editions/${today.date}.r${corrected.revision}.json`);
  assert.deepEqual(JSON.parse(target.live[path]), corrected);
  assert.deepEqual(JSON.parse(target.live[todayPath]), today);
  assert.equal(target.missing.length, 2);
  writePreview("corrected", target.live);
});

test("a failed deployment leaves the queue retryable and a parallel trigger does not deploy", async () => {
  const { db, sqlite, queue } = setup();
  queue(today);
  const target = cloudflare();
  target.fail(true);
  await assert.rejects(
    publishDue(db, day, async (publication) => {
      assert.equal(await publishDue(db, day, assert.fail), 0);
      await target.deploy(publication);
    }),
    /Cloudflare PUT/,
  );
  assert.deepEqual(target.live, {});
  assert.equal(
    sqlite.prepare("SELECT count(*) AS count FROM editions WHERE published = 1").get().count,
    0,
  );
  target.fail(false);
  assert.equal(await publishDue(db, day, target.deploy), 2);
  assert.equal(await publishDue(db, day, assert.fail), 0);
});

test("publishes eligible corrections for only the requested published date", async () => {
  const { db, sqlite, queue } = setup();
  const target = cloudflare();
  queue(today);
  await publishDue(db, day, target.deploy);

  const correction = { ...today, revision: today.revision + 1 };
  const laterCorrection = { ...today, revision: today.revision + 2 };
  const earlierCorrection = { ...today, date: "2026-11-26", revision: 8 };
  const newDay = { ...today, date: "2026-11-28" };
  const upcoming = { ...today, date: "2026-11-29" };
  queue(correction);
  queue(laterCorrection, "2026-11-27T12:00:00Z");
  queue(earlierCorrection);
  queue(newDay, "2026-11-27T00:00:00Z");
  queue(upcoming);

  const through = day + 3600;
  assert.equal(await publishDue(db, through, assert.fail, { correctionDate: newDay.date }), 0);
  assert.equal(await publishDue(db, through, target.deploy, { correctionDate: today.date }), 1);
  const path = `/editions/${today.date}.r${correction.revision}.json`;
  assert.deepEqual(JSON.parse(target.live["/archive.json"]), {
    latest: today.date,
    editions: { [earlierCorrection.date]: olderPath, [today.date]: path },
  });
  assert.deepEqual(JSON.parse(target.live[path]), correction);
  assert.deepEqual(JSON.parse(target.live[todayPath]), today);
  assert.equal(target.missing.length, 2);
  assert.equal(
    sqlite.prepare("SELECT count(*) AS count FROM editions WHERE published = 0").get().count,
    4,
  );
  assert.equal(await publishDue(db, through, assert.fail, { correctionDate: today.date }), 0);
});

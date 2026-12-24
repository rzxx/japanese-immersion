import { spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { unstable_readConfig } from "wrangler";
import { publishDue } from "../src/publication.ts";
import { deployAssets } from "../src/static-assets.ts";

function wranglerToken(config) {
  const cli = fileURLToPath(new URL("../node_modules/wrangler/bin/wrangler.js", import.meta.url));
  const result = spawnSync(process.execPath, [cli, "auth", "token", "--json", "--config", config], {
    encoding: "utf8",
  });
  const credentials = result.status === 0 ? JSON.parse(result.stdout) : {};
  if (!credentials.token) {
    throw new Error("Sign in with Wrangler or set CLOUDFLARE_API_TOKEN to publish a correction.");
  }
  return credentials.token;
}

function remoteDatabase(url, token) {
  async function execute(batch) {
    const response = await fetch(url, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ batch }),
      signal: AbortSignal.timeout(20000),
    });
    const { success, result, errors } = await response.json();
    if (
      !response.ok ||
      !success ||
      result?.length !== batch.length ||
      result.some((item) => !item.success)
    ) {
      const codes = errors?.map(({ code }) => code).join(", ") || "no error code";
      throw new Error(`Cloudflare D1 query failed (${response.status}, ${codes})`);
    }
    return result;
  }

  function prepare(sql, params = []) {
    const query = { sql, params };
    const read = async () => (await execute([query]))[0];
    return {
      query,
      bind: (...values) => prepare(sql, values.map(String)),
      all: read,
      run: read,
      first: async (column) => {
        const [row] = (await read()).results;
        return (column === undefined ? row : row?.[column]) ?? null;
      },
    };
  }

  return { prepare, batch: (statements) => execute(statements.map(({ query }) => query)) };
}

const {
  values: { date },
} = parseArgs({ options: { date: { type: "string" } } });
const parsed = new Date(`${date}T00:00:00Z`);
if (
  !/^\d{4}-\d{2}-\d{2}$/.test(date) ||
  !Number.isFinite(parsed.getTime()) ||
  !parsed.toISOString().startsWith(date)
) {
  throw new Error("Use pnpm public:correct --date YYYY-MM-DD to publish a queued correction.");
}

const config = fileURLToPath(new URL("../.env.publisher.jsonc", import.meta.url));
const { account_id: account, d1_databases, vars } = unstable_readConfig({ config });
const database = d1_databases.find(({ binding }) => binding === "DB")?.database_id;
const worker = vars.PUBLIC_WORKER;
if (!account || !database || !worker)
  throw new Error("Configure the publisher account, DB, and public Worker.");
const token = wranglerToken(config);
const databaseUrl = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(account)}/d1/database/${encodeURIComponent(database)}/query`;
const settings = {
  CLOUDFLARE_ACCOUNT_ID: account,
  CLOUDFLARE_API_TOKEN: token,
  PUBLIC_WORKER: worker,
};

const count = await publishDue(
  remoteDatabase(databaseUrl, token),
  Math.floor(Date.now() / 1000),
  (publication) => deployAssets(settings, publication),
  { correctionDate: date },
);
if (count === 0) {
  console.error(
    `No correction was published for ${date}. Check the queue and any active publication.`,
  );
  process.exitCode = 1;
} else {
  console.log(`Published ${count} correction(s) for ${date}.`);
}

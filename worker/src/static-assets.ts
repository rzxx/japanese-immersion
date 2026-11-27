import { assetFingerprint, type Publication } from "./publication.ts";

type AssetSession = { jwt: string; buckets: string[][] };
type DeploySettings = {
  CLOUDFLARE_ACCOUNT_ID: string;
  CLOUDFLARE_API_TOKEN?: string;
  PUBLIC_WORKER: string;
};

export const assetHeaders = `/archive.json
  Access-Control-Allow-Origin: *
  Cache-Control: public, max-age=0, must-revalidate
/editions/*
  Access-Control-Allow-Origin: *
  Cache-Control: public, max-age=31536000, immutable
`;

export async function deployAssets(
  env: DeploySettings,
  { manifest, read }: Publication,
  request: typeof fetch = fetch,
): Promise<void> {
  const {
    CLOUDFLARE_ACCOUNT_ID: account,
    CLOUDFLARE_API_TOKEN: token,
    PUBLIC_WORKER: worker,
  } = env;
  if (!account || !token || !worker)
    throw new Error("Set the Cloudflare account, deploy token, and public Worker name");
  const api = `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(account)}/workers`;
  const script = `/scripts/${encodeURIComponent(worker)}`;

  async function send<T>(
    path: string,
    method: string,
    body: string | FormData,
    credential = token,
  ): Promise<T> {
    const headers = new Headers({ Authorization: `Bearer ${credential}` });
    if (typeof body === "string") headers.set("Content-Type", "application/json");
    const response = await request(api + path, {
      method,
      headers,
      body,
      signal: AbortSignal.timeout(20000),
    });
    const result = await response.json<{
      success: boolean;
      result: T;
      errors?: { code: number }[];
    }>();
    if (!response.ok || !result.success) {
      throw new Error(
        `Cloudflare ${method} ${path} failed (${response.status}, ${result.errors?.map(({ code }) => code).join(", ") ?? "no error code"})`,
      );
    }
    return result.result;
  }

  const session = await send<AssetSession>(
    `${script}/assets-upload-session`,
    "POST",
    JSON.stringify({ manifest }),
  );
  const paths = new Map(Object.entries(manifest).map(([path, { hash }]) => [hash, path]));
  let completion = session.buckets.some((bucket) => bucket.length > 0) ? undefined : session.jwt;
  for (const bucket of session.buckets) {
    if (bucket.length === 0) continue;
    const form = new FormData();
    for (const hash of bucket) {
      const path = paths.get(hash);
      if (path === undefined) throw new Error("Cloudflare requested an unlisted asset");
      const document = await read(path);
      if ((await assetFingerprint(document)).hash !== hash)
        throw new Error(`Asset changed at ${path}`);
      const body = new TextEncoder().encode(document).toBase64();
      form.append(hash, new File([body], hash, { type: "application/json" }));
    }
    const uploaded = await send<{ jwt?: string } | null>(
      "/assets/upload?base64=true",
      "POST",
      form,
      session.jwt,
    );
    completion = uploaded?.jwt ?? completion;
  }
  if (!completion) throw new Error("Cloudflare did not confirm completion of the asset upload");

  const form = new FormData();
  form.set(
    "metadata",
    JSON.stringify({
      compatibility_date: "2026-11-26",
      assets: { jwt: completion, config: { not_found_handling: "none", _headers: assetHeaders } },
    }),
  );
  await send(script, "PUT", form);
}

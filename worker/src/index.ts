function isDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00Z`);
  return Number.isFinite(date.getTime()) && date.toISOString().startsWith(value);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== "/v1/editions/latest") {
      return Response.json({ error: "Not found" }, { status: 404 });
    }
    if (request.method !== "GET") {
      return Response.json(
        { error: "Method not allowed" },
        { status: 405, headers: { Allow: "GET" } },
      );
    }

    const through = url.searchParams.get("through") ?? new Date().toISOString().slice(0, 10);
    if (!isDate(through)) {
      return Response.json({ error: "Expected a date in YYYY-MM-DD format" }, { status: 400 });
    }

    const edition = await env.DB.prepare(
      "SELECT document FROM editions WHERE date <= ? ORDER BY date DESC LIMIT 1",
    )
      .bind(through)
      .first<string>("document");

    return edition === null
      ? Response.json({ error: "No edition available" }, { status: 404 })
      : new Response(edition, { headers: { "Content-Type": "application/json; charset=utf-8" } });
  },
} satisfies ExportedHandler<Env>;

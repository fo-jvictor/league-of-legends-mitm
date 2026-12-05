# Roadmap

Feature status and backlog, focused on bug bounty against Riot's services. Update it when you finish or plan something.

## Done

- ClientConfig proxy + dynamic HTTP reverse proxies + TCP tunnels (LCDS).
- `system.yaml` rewrite/restore; Riot Client launcher.
- Proxy fixes: virtual threads (concurrency), correct gzip/`Content-Length`, restricted headers filtered, tunnel remote port taken from the yaml, remote connection inside the handler (doesn't block the accept).
- GUI: sortable table with duration/size, advanced filter (`host:`/`path:`/`method:`/`status:` + free text), Ctrl+F search in the body, copy menu (URL/cURL/body/headers), pause capture, auto-scroll, show/hide columns, highlighted host + wrapped URL.
- **Repeater:** resend an edited request (method/URL/headers/body), without following redirects, with gzip and line wrap. Closable tabs.
- **Triage (highlighting):** the "Flags" column automatically marks requests with auth (`A`), `Set-Cookie` (`C`), token/JWT (`T`) and IDs/UUID (`#`); `flag:auth|cookie|token|id|any|none` filter and an "Only flagged" checkbox. Logic in `ui/RequestFlags`.
- **Triage (dedup):** the **Endpoints** window (toolbar button) aggregates by normalized endpoint (method + host + path with UUID/number → `{id}`) with a counter, status/flags; double-click filters the main window to that endpoint. Classes `ui/EndpointKey`, `ui/EndpointTableModel`, `ui/EndpointsFrame`.
- **Binary body decoding:** non-text bodies (protobuf, gzip/zlib/deflate, telemetry) are detected and decoded in the detail panel — recursive decompression + schema-less protobuf decoder (field/type/value) + hex dump, with a banner indicating the type. `RequestLog` now stores the raw bytes. Classes `ui/BodyDecoder` and `ui/ProtobufDecoder`.
- **Session logs + HAR export:** `SessionLogger` writes a running .txt (one line per request, table-style) under `~/.league-of-legends-mitm/logs/` on each run; the **"Export HAR"** button exports the whole capture as HAR 1.2 (headers + bodies, binary as base64), re-importable in Burp/DevTools and useful as evidence. Classes `ui/SessionLogger` and `ui/HarExporter`. (HAR *import* stays in the next-up list.)
- **Match & Replace:** the **Match & Replace** window (toolbar button) with rules applied by the proxy in real time: rewrites the URL, headers (set/remove) and body of the **request**, and the headers/body of the **response**. Literal or regex match (with `$1` in the replacement), optional host filter, per-rule on/off. Modified requests/responses get a `✎ Match & Replace` mark in the detail panel. Logic in `proxy/MatchReplaceRule` + `proxy/MatchReplaceEngine`; UI in `ui/MatchReplaceFrame`/`MatchReplaceTableModel`/`MatchReplaceCellRenderer`/`MatchReplaceRuleDialog`.

## Next up (suggested order for bug bounty)

1. **Search and history in the Repeater** — Ctrl+F in the response; per-tab send history.
2. **Breakpoints / intercept** — pause a request/response that matches a rule, edit it and release.
3. **Scope** — list of the program's in-scope hosts; out-of-scope is greyed out or not captured.
4. **Load session** — *import* a HAR back into the table (the **export** is already done, see above). The read/replay side is still missing.
5. **TCP connections tab** — LCDS tunnel metadata (low priority: the content is binary/TLS).

## Technical debt

- Runtime credential logging: now gated behind `--debug-auth` and always masked (`proxy/AuthLog`). Captured `.txt`/`.har` files still contain real tokens — keep them outside the repo (`~/.league-of-legends-mitm/`).
- Generate an executable jar (shade/assembly with `Main-Class`) and/or an `exec` plugin.

## Done (previously technical debt)

- **Automated tests (JUnit 5):** `SystemYamlManager` (rewrite/restore + stale-backup recovery), `HttpReverseProxyServer.cleanSetCookieHeader`, `UrlRewriter.isExcluded`/`rewriteUrls`, `RequestFilter`. In `src/test/java`; run in IntelliJ or `mvn test`.
- **`system.yaml` recovery:** `Main --restore` restores the backup without starting proxies/GUI or relaunching the client; `restore-system-yaml.bat` at the root is the shortcut. (The normal rewrite already restores a stale backup before rewriting.)

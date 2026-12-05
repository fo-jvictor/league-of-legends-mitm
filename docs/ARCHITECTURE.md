# Architecture

Flow and class details. Read this when you're going to touch the proxies, the yaml, or the lifecycle. Short overview: `../CLAUDE.md`.

## Packages

```
org.example
├── Main                      # entry point and orchestration
├── launcher/
│   └── RiotClientLauncher    # kills and relaunches the Riot/League processes
├── resolver/
│   └── RiotInstallationResolver  # locates system.yaml and RiotClientServices.exe
├── yaml/
│   └── SystemYamlManager     # backup, rewrite and restore of system.yaml
├── lifecycle/
│   └── ProxyLifecycleManager # singleton: owner of all servers
├── proxy/
│   ├── ConfigProxyServer     # clientconfig HTTP proxy (port 21123)
│   ├── HttpReverseProxyServer# dynamic HTTP reverse proxy (1 per host)
│   ├── HttpProxySupport      # shared HTTP plumbing (headers, gzip, sending)
│   ├── UrlRewriter           # finds URLs, starts local proxies and substitutes
│   ├── AuthLog              # --debug-auth flag (off by default) + token masking on stdout
│   ├── MatchReplaceRule      # one rewrite rule (request/response)
│   ├── MatchReplaceEngine    # singleton: rules + application in the proxy
│   ├── TunnelProxyServer     # raw TCP tunnel (LCDS/RTMP)
│   └── TunnelConnectionHandler # bidirectional pipe of one TCP connection
└── ui/                       # see the "UI" section
```

## Recovery (`Main --restore`)

- `java org.example.Main --restore` (or `-restore`/`restore`) resolves `system.yaml`, calls `SystemYamlManager.restore()` and exits — **without** starting proxies, the GUI, or relaunching the client. It's the way out when the app was force-killed (taskkill/crash) and `system.yaml` was left pointing at local ports. Shortcut: `restore-system-yaml.bat` at the root.
- Redundant safety net: the normal rewrite (`rewrite()`) also restores a stale `system.yaml.backup` before rewriting.

## Tests (`src/test/java`, JUnit 5)

- `yaml/SystemYamlManagerTest` — rewrite redirects LCDS and creates a backup; restore returns to the original and deletes the backup; rewrite recovers from a stale modified yaml. Uses `@TempDir` and a yaml with excluded hosts only (doesn't start real proxies).
- `proxy/HttpReverseProxyServerTest` — `cleanSetCookieHeader` (now package `static`) strips only `Domain=`/`Secure`.
- `proxy/AuthLogTest` — masking: JWT and sensitive fields (password/token) redacted, `Authorization`/`Cookie` headers redacted, normal headers intact, flag off by default.
- `proxy/UrlRewriterTest` — `isExcluded` (CDN/static vs. real APIs) and `rewriteUrls` leaves excluded URLs intact.
- `ui/RequestFilterTest` — filter DSL (`host:`/`path:`/`method:`/`status:`/`flag:`, free text, negation, AND).
- `ui/HarExporterTest` — exports request/response, base64 of a binary body, and a pending request (status 0).
- `ui/SessionLoggerTest` — the log line mirrors the table columns (method/status/host/path/flags) and the pending state.
- Run in IntelliJ or `mvn test` (surefire).

## Startup flow (`Main`)

1. `RiotInstallationResolver.resolveSystemYaml()` finds `system.yaml` (via Riot metadata in `ALLUSERSPROFILE`, with a fallback across drives C:–F:).
2. `SystemYamlManager` makes a backup (`system.yaml.backup`) and **rewrites**:
   - Swaps `lcds:` blocks → `lcds_host: 127.0.0.1` and `lcds_port:` for a sequential local port (base `21110`), storing `localPort → (relayHost, remotePort)`. The `relayHost` becomes `feapp.<region>.lol.pvp.net`.
   - `UrlRewriter.rewriteUrls` replaces each http(s) URL with `http://127.0.0.1:<port>` of a dynamic reverse proxy (respecting the exclusion list).
3. `ProxyLifecycleManager.initialize(yaml)` creates the singleton.
4. `startConfigProxy(21123)` starts the `ConfigProxyServer`.
5. `startTunnelProxies()` starts one `TunnelProxyServer` per entry in the LCDS port map.
6. The Swing GUI (`RequestVisualizerFrame`) is opened.
7. `RiotClientLauncher.launch(21123)` kills the Riot/League processes and relaunches `RiotClientServices.exe` with `--client-config-url=http://127.0.0.1:21123` and `--launch-product=league_of_legends`.
8. Waits for `exit`/`quit` on stdin; if there's no console, waits indefinitely (closing the window ends it).
9. The shutdown hook + `finally` call `ProxyLifecycleManager.close()`, which closes everything and **restores `system.yaml`**.

## ConfigProxyServer (port 21123)

- Forwards each request to `https://clientconfig.rpg.riotgames.com` + path.
- If the response is JSON: `modifyConfigJson` walks it recursively (objects and arrays) and remaps `*lcds_host`/`*lcds_port` keys to the local tunnel; then `UrlRewriter.rewriteUrls` swaps all remaining URLs for local proxies.
- Uses `HttpProxySupport` to build the upstream request, decompress gzip, and send the response.

## HttpReverseProxyServer (dynamic, 1 per host)

- Created on demand by `ProxyLifecycleManager.getOrCreateProxyPort(hostUrl)` on port `0` (the OS picks a free one; no check-then-bind race).
- Forces **HTTP/1.1** to match the client.
- `cleanSetCookieHeader` strips `Domain=` and `Secure` from `Set-Cookie`, so the client stores the cookie under `127.0.0.1` and resends it.
- Auth debug: when the host contains `authenticate` **and** the `--debug-auth` flag is on, it prints inbound/outbound headers and the body — **masked** by `proxy/AuthLog` (tokens/passwords redacted). Off by default. The JSON response preview is always masked. See CLAUDE.md.
- **Match & Replace:** before forwarding, it calls `MatchReplaceEngine.applyRequest` (rewrites `targetUrl`, mutates the `exchange` headers and the body); after `decodeBody`, it copies the response headers into a case-insensitive map and calls `applyResponse` (rewrites headers/body). The log records what was **actually** sent/received and marks `RequestLog.matchReplaceApplied` when a rule acted.

## HttpProxySupport (shared)

- `buildUpstreamRequest`: copies client headers except those restricted by `HttpClient` (`host`, `content-length`, `connection`, `expect`, `upgrade`, hop-by-hop) and the encoding ones; forces `Accept-Encoding: gzip`.
- `decodeBody`: decompresses gzip.
- `sendResponse`: uses `-1` (no body) for HEAD/204/304/1xx/empty body — `0` would mean "chunked".
- `isSkippedResponseHeader`: strips `content-length`/`transfer-encoding`/`content-encoding`/`connection`/`keep-alive` and `:` pseudo-headers.
- `sendBadGateway`: 502 tolerant of already-sent headers.

## UrlRewriter

- A regex finds `https?://...`; `EXCLUDED` lists hosts that must not be proxied (CDN, youtube, vivox, support/legal pages, etc.).
- For each non-excluded URL, it gets/creates a local proxy and substitutes the `127.0.0.1:<port>` URL.

## TCP tunnel (LCDS/RTMP)

- `TunnelProxyServer` listens on `127.0.0.1:<localPort>`; for each accepted connection it creates a `TunnelConnectionHandler` that **connects to the remote host inside the handler** (with a 10s timeout), so `accept()` is never blocked by a slow remote.
- The remote port comes from the yaml's `lcds_port` (default `2099`).
- `TunnelConnectionHandler` does a bidirectional pipe on virtual threads, with half-close (`shutdownOutput`) at the end of each direction. Handlers remove themselves from the set when they close.

## UI (`org.example.ui`)

- **Model/events:** `RequestLog` (one request; mutable fields are `volatile` since they're written by the proxies and read by the EDT; stores the body as **raw bytes** via `setRequest/ResponseBodyBytes` in addition to the best-effort UTF-8 String, to decode binary bodies without losing data), `RequestLogManager` (pub/sub singleton, max 1000 logs, supports pause).
- **Main window:** `RequestVisualizerFrame` — table (`RequestTableModel` + `RequestTableCellRenderer`), debounced filter via `RequestFilter` (DSL `host:`/`path:`/`method:`/`status:`, free text searches URL/headers/bodies, `-` negates), `ColumnChooser` (show/hide/reset columns; fires `onChange` to persist), a **"Method ▾"** button with a multi-select menu of HTTP methods (empty `Set<String>` = all; combined with the text filter via AND), an **"Auth ▾"** button with a multi-select menu to isolate the login/token flow — categories (ledge Bearer origin = `login-queue`+`session/create`, tokens/JWT, auth headers, Set-Cookie, login/RSO host, entitlements) combine with **OR** among themselves and are ANDed with the rest; `authMatcher` maps each category to flags/host, without touching the text field, a context menu (Send to Repeater, copy URL/cURL/body/headers), pause and auto-scroll.
- **Preferences (`Settings`):** persists the last toolbar settings — hidden columns, auto-scroll, only-flagged and selected methods — in a `settings.properties` under `~/.league-of-legends-mitm/`. Singleton `getInstance()` (test hook `useForTests(File)`); each setter writes immediately and all I/O is best-effort (a failure doesn't break the UI). The frame loads at boot and subscribes to the changes (checkboxes, method menu, `ColumnChooser.setOnChange`).
- **Detail:** `RequestDetailPanel` — host highlighted + wrapped URL, body/headers tabs, Ctrl+F search with highlighting, cached body formatting (medium ones formatted in the background). Each tab (response body, request body, headers) has a floating **⧉** button in the top-right corner (`copyableArea`/`createCopyButton`) that copies the **full** content (via `fullBody`, not the truncated displayed text) to the clipboard, with a "✓" feedback. **Large bodies:** above ~1 MB they're not pretty-printed (blows CPU/memory) and the display is **truncated** at ~200 KB (`MAX_RENDER_CHARS`) — the `JTextArea` layout runs on the EDT and would freeze the whole app; the full content is available via the context menu's "Copy response/request body". **Binary bodies** (protobuf, compressed, telemetry): `BodyDecoder.isBinary` detects them and `BodyDecoder.decode` tries gzip/zlib/deflate (recursive) and schema-less protobuf (`ProtobufDecoder` — field/type/value, nested), falling back to a hex dump; the display gets a `⬢ binary body — <type>` banner indicating what was decoded.
- **Repeater:** `HttpSender` (sends 1 edited request; **does not follow redirects**; drops and reports restricted headers; decodes gzip), `RepeaterPanel` (edit method/URL/headers/body and view the response; line wrap on; JSON body is **pretty-printed on load**, with **Format JSON** / **Minify** / **Raw** buttons — the last restores the exact original body, since `org.json` reorders keys), `RepeaterFrame` (closable tabs).
- **Triage (highlighting):** `RequestFlags` computes bug-bounty flags per request (AUTH/COOKIE/TOKEN/ID) from headers, URL and bodies; `RequestLog.getFlags()` caches them (invalidated when the response arrives). The "Flags" column renders colored letters (`RequestFlags.html/tooltip`, fixed and safe content), and `RequestFilter` accepts `flag:...`.
- **Triage (dedup):** `EndpointKey` normalizes the path (UUID/number/long hex → `{id}`, query discarded) and defines an endpoint's identity; `EndpointTableModel` aggregates by `EndpointKey` (counter, last status, OR'd flags); `EndpointsFrame` is a window that listens to the live log and, on double-click, asks the main window to filter (`method:`/`host:`/static prefix).
- **Match & Replace:** `proxy/MatchReplaceRule` is a rule (target REQUEST/RESPONSE × URL/HEADER/BODY, literal/regex match, host filter, volatile `enabled`, Pattern compiled on demand); `proxy/MatchReplaceEngine` is the singleton that holds the rules (`CopyOnWriteArrayList`, pub/sub) and applies them in `HttpReverseProxyServer`. UI: `ui/MatchReplaceFrame` (add/edit/remove/reorder; order = application order), `MatchReplaceTableModel`, `MatchReplaceCellRenderer`, `MatchReplaceRuleDialog`.
- **Logs / export:** `SessionLogger` (singleton) listens to `RequestLogManager` and writes **one line per completed request** in a per-session .txt under `~/.league-of-legends-mitm/logs/mitm-log-<timestamp>.txt`, mirroring the table (time · method · status · host/path · duration · size · flags); writes are synchronized and flushed per line (survives a kill), deduped by id, started in `Main`. `HarExporter` exports everything captured as **HAR 1.2** (**"Export HAR"** toolbar button → `JFileChooser` → background write): request/response with headers and bodies (binary bodies as base64 via `content.encoding`), re-importable in Burp/DevTools and useful as report evidence.
- **Support:** `Theme` (colors/fonts/formatting, `hex()`), `CurlBuilder`, `BodyFormatter`, `BodyDecoder` (binary detection + gzip/zlib/deflate + hex dump), `ProtobufDecoder` (schema-less protobuf), `SimpleDocumentListener`, `UndoSupport` (installs undo/redo — Ctrl+Z / Ctrl+Y / Ctrl+Shift+Z — on editable fields; Swing has no undo by default; groups edits close in time so a single Ctrl+Z undoes the whole burst; install it **after** the initial `setText`).

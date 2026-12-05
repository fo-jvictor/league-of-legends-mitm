# CLAUDE.md

Guide for AI-assisted development of this project. Keep this file **short** — it is read in every session. Deep details go in `docs/`.

## What it is

A MITM (man-in-the-middle) proxy for the League of Legends / Riot Client, in **Java 21 + Swing**. It intercepts the client's HTTP and TCP traffic by redirecting everything to `127.0.0.1`, shows the requests in a GUI, and lets you resend them edited (Repeater). Author's goal: **authorized security research** on the author's own client traffic.

## How it works (overview)

1. Finds and backs up LoL's `system.yaml`, then rewrites the LCDS hosts and the http(s) URLs to point at local ports.
2. Starts a **ConfigProxy** (port `21123`) that sits between the client and `clientconfig.rpg.riotgames.com` and rewrites the JSON config to route everything through local proxies.
3. Starts **dynamic HTTP reverse proxies** (one per host) and **TCP tunnels** (LCDS/RTMP) as needed.
4. Kills the Riot/League processes and relaunches the Riot Client with `--client-config-url` pointing at the local ConfigProxy.
5. The Swing GUI records every request; on exit, it restores the original `system.yaml`.

Detailed flow and class map: see **`docs/ARCHITECTURE.md`**.
Backlog and planned features: see **`docs/ROADMAP.md`**.

## Build and run

- **JDK 21** required (uses virtual threads, switch patterns). On this machine: `C:\Users\jvict\.jdks\liberica-21.0.4`.
- Dependencies (Maven): `snakeyaml` 2.2, `org.json` 20240303. Main class: `org.example.Main`.
- Normal build: via IntelliJ, or `mvn compile` / `mvn package`. (Note: `mvn` may not be on this machine's PATH; the Liberica JDK 21 is at the path above.)
- **Running for real requires administrator privileges**: the app writes to `system.yaml` inside the Riot installation and kills/relaunches the client's processes. Running it closes any open LoL.
- **Tests:** JUnit 5 in `src/test/java` — run via IntelliJ or `mvn test`. Targets: yaml rewrite, `cleanSetCookieHeader`, `UrlRewriter`, `RequestFilter` (pure, don't start proxies).
- **Recovery:** if the app was force-killed and LoL stopped connecting, `Main --restore` (or `restore-system-yaml.bat`) puts the original `system.yaml` back from the backup, without starting anything.
- There is no `exec` plugin or executable jar configured yet (see ROADMAP).

## Conventions

- Concurrency with **virtual threads** (`Executors.newVirtualThreadPerTaskExecutor()`), not fixed pools.
- Shared HTTP logic lives in `proxy/HttpProxySupport` and `proxy/UrlRewriter`; don't duplicate it.
- UI colors and fonts only in `ui/Theme`; don't hardcode a new `Color` in the screens.
- Proxies decompress gzip and strip `Content-Encoding`/`Content-Length` before forwarding.
- The **Repeater does not follow redirects** (seeing the 3xx is the point); the proxies follow `NORMAL`.

## Gotchas / important decisions

- **Auth logging is off by default.** The verbose dump of login headers/body (`HttpReverseProxyServer`, host containing `authenticate`) only runs with the `--debug-auth` flag (or `-Dauth.debug=true`); even when enabled, tokens/credentials go through `proxy/AuthLog` and come out **masked** on stdout. The JSON response preview is always masked too (the token endpoints return `access_token`/`id_token` there). The GUI still shows the full body locally — the masking only protects the console (which may end up in a screenshot/shared terminal). No secrets are ever committed in the code; the runtime capture (`.txt`/`.har` logs) lives in `~/.league-of-legends-mitm/`, outside the repo.
- **`system.yaml` can be left modified** if the process is force-killed (taskkill/crash) before the shutdown hook runs. The backup sits in `system.yaml.backup` next to it; on the next run it is restored before rewriting. To restore right away, without starting the app: `Main --restore` / `restore-system-yaml.bat`.
- Keep tests/validation against fake local servers (localhost); never hit Riot's real servers unless necessary.

## Working with AI

- When you change the architecture (new proxy, new flow, new screen), **update `docs/ARCHITECTURE.md`** and, if you change a build/convention/gotcha, this file.
- When you finish or plan a feature, update `docs/ROADMAP.md`.
- Research: only inspect your own client traffic; follow Riot's terms of service; record the steps; don't degrade other players' service.

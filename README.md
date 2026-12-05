# league-of-legends-mitm

A man-in-the-middle (MITM) proxy for the **League of Legends / Riot Client**, written in **Java 21 + Swing**.

It intercepts the client's HTTP and TCP traffic by redirecting everything to `127.0.0.1`, shows each request in a GUI, and lets you resend requests edited (a Burp-style Repeater). Built for **authorized bug bounty research** against Riot's services.

> ⚠️ **Responsible use.** This tool only inspects **your own** client traffic on **your own** machine. Use it only within the rules and scope of Riot's bug bounty program (HackerOne). Do not attack other players' accounts or degrade the service. You are responsible for how you use it.

## Features

- **Live capture** of the client's HTTP(S) and TCP (LCDS/RTMP) traffic, with a sortable table (method, status, host/path, duration, size).
- **Advanced filter** DSL (`host:` / `path:` / `method:` / `status:` / `flag:` + free text) plus multi-select Method and Auth filters.
- **Auto-triage flags** — requests carrying auth, `Set-Cookie`, tokens/JWT or IDs are flagged automatically; an **Endpoints** view deduplicates by normalized endpoint.
- **Repeater** — resend an edited request (method/URL/headers/body); does not follow redirects.
- **Match & Replace** — rules that rewrite requests/responses in real time (literal or regex).
- **Binary body decoding** — gzip/zlib/deflate and schema-less protobuf, with a hex-dump fallback.
- **Session log + HAR export** — a running `.txt` per session and a full **HAR 1.2** export (re-importable in Burp/DevTools).

## Requirements

- **JDK 21** (uses virtual threads and switch patterns).
- Maven dependencies: `snakeyaml` 2.2, `org.json` 20240303.
- **Windows** with League of Legends / Riot Client installed.
- **Administrator privileges** to run — the app writes to `system.yaml` inside the Riot installation and kills/relaunches the client's processes.

## Build

```
mvn package
```

Main class: `org.example.Main`.

## Run

Run as administrator. The app will:

1. Back up and rewrite LoL's `system.yaml` to point LCDS hosts and http(s) URLs at local ports.
2. Start a ConfigProxy (port `21123`), dynamic HTTP reverse proxies (one per host) and TCP tunnels.
3. Kill the Riot/League processes and relaunch the Riot Client through the local ConfigProxy.
4. Open the Swing GUI, recording every request.

On exit it restores the original `system.yaml`.

### Recovery

If the app is force-killed before it can clean up, `system.yaml` may be left pointing at local ports and the client won't connect. Restore the original from the backup without starting anything:

```
java org.example.Main --restore
```

(or run `restore-system-yaml.bat`).

## Documentation

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — flow and class map.
- [`docs/ROADMAP.md`](docs/ROADMAP.md) — feature status and backlog.

# league-of-legends-mitm

A man-in-the-middle (MITM) proxy for the **League of Legends / Riot Client**, in **Java 21 + Swing**.

It transparently routes the client's traffic through `127.0.0.1`, shows every request in a GUI, and lets you inspect, filter, replay and rewrite them — a lightweight, LoL-focused take on a Burp-style intercepting proxy.

> Inspects **your own** client traffic on **your own** machine. Use it responsibly.

## Screenshots

**Main window** — live request table with triage flags, filters and a detail panel:

![Request Visualizer](docs/images/request-visualizer.png)

**Repeater** — resend an edited request and inspect the response:

![Repeater](docs/images/repeater.png)

## Features

- **Live capture** of the client's HTTP(S) and raw TCP (LCDS) traffic in a sortable table.
- **Repeater** — resend an edited request (method/URL/headers/body).
- **Match & Replace** — rewrite requests/responses on the fly (literal or regex).
- **Filtering & triage** — a filter DSL plus automatic flags and an endpoint-dedup view.
- **HAR export** — dump the whole capture as HAR 1.2 (re-importable in Burp/DevTools).

## Build & run

Requires **JDK 21** (Windows, with LoL installed). Build with `mvn package`; main class `org.example.Main`.

Running must be done as **administrator** — the app rewrites LoL's `system.yaml`, relaunches the client through the local proxy, and restores the config on exit.

If the app is force-killed before it can clean up, restore the original config with `java org.example.Main --restore` (or `restore-system-yaml.bat`).

## Docs

- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — flow and class map.
- [`docs/ROADMAP.md`](docs/ROADMAP.md) — feature status and backlog.

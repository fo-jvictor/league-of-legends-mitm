# Arquitetura

Detalhe do fluxo e das classes. Leia quando for mexer nos proxies, no yaml ou no ciclo de vida. Visão curta: `../CLAUDE.md`.

## Pacotes

```
org.example
├── Main                      # ponto de entrada e orquestração
├── launcher/
│   └── RiotClientLauncher    # mata e relança os processos Riot/League
├── resolver/
│   └── RiotInstallationResolver  # localiza system.yaml e RiotClientServices.exe
├── yaml/
│   └── SystemYamlManager     # backup, reescrita e restauração do system.yaml
├── lifecycle/
│   └── ProxyLifecycleManager # singleton: dono de todos os servidores
├── proxy/
│   ├── ConfigProxyServer     # proxy HTTP do clientconfig (porta 21123)
│   ├── HttpReverseProxyServer# proxy HTTP reverso dinâmico (1 por host)
│   ├── HttpProxySupport      # plumbing HTTP compartilhado (headers, gzip, envio)
│   ├── UrlRewriter           # acha URLs, sobe proxies locais e substitui
│   ├── AuthLog              # flag --debug-auth (off por padrão) + mascaramento de tokens no stdout
│   ├── MatchReplaceRule      # uma regra de reescrita (request/response)
│   ├── MatchReplaceEngine    # singleton: regras + aplicação no proxy
│   ├── TunnelProxyServer     # túnel TCP cru (LCDS/RTMP)
│   └── TunnelConnectionHandler # pipe bidirecional de uma conexão TCP
└── ui/                       # ver seção "UI"
```

## Recuperação (`Main --restore`)

- `java org.example.Main --restore` (ou `-restore`/`restore`) resolve o `system.yaml`, chama `SystemYamlManager.restore()` e sai — **sem** subir proxies, GUI ou relançar o cliente. É a saída quando o app foi morto à força (taskkill/crash) e o `system.yaml` ficou apontando para portas locais. Atalho: `restore-system-yaml.bat` na raiz.
- Rede de segurança redundante: a reescrita normal (`rewrite()`) também restaura um `system.yaml.backup` obsoleto antes de reescrever.

## Testes (`src/test/java`, JUnit 5)

- `yaml/SystemYamlManagerTest` — rewrite redireciona LCDS e cria backup; restore volta ao original e apaga o backup; rewrite recupera de um yaml modificado obsoleto. Usa `@TempDir` e yaml só com hosts excluídos (não sobe proxies reais).
- `proxy/HttpReverseProxyServerTest` — `cleanSetCookieHeader` (agora `static` de pacote) remove só `Domain=`/`Secure`.
- `proxy/AuthLogTest` — mascaramento: JWT e campos sensíveis (password/token) redigidos, headers `Authorization`/`Cookie` redigidos, headers normais intactos, flag off por padrão.
- `proxy/UrlRewriterTest` — `isExcluded` (CDN/estáticos vs. APIs reais) e `rewriteUrls` deixa URLs excluídas intactas.
- `ui/RequestFilterTest` — DSL do filtro (`host:`/`path:`/`method:`/`status:`/`flag:`, texto livre, negação, AND).
- `ui/HarExporterTest` — exporta request/response, base64 de corpo binário, e request pendente (status 0).
- `ui/SessionLoggerTest` — a linha do log espelha as colunas da tabela (método/status/host/path/flags) e o estado pendente.
- Rodam no IntelliJ ou `mvn test` (surefire).

## Fluxo de inicialização (`Main`)

1. `RiotInstallationResolver.resolveSystemYaml()` acha o `system.yaml` (via metadados da Riot em `ALLUSERSPROFILE`, com fallback por drives C:–F:).
2. `SystemYamlManager` faz backup (`system.yaml.backup`) e **reescreve**:
   - Troca blocos `lcds:` → `lcds_host: 127.0.0.1` e `lcds_port:` por uma porta local sequencial (base `21110`), guardando `portaLocal → (relayHost, remotePort)`. O `relayHost` vira `feapp.<região>.lol.pvp.net`.
   - `UrlRewriter.rewriteUrls` substitui cada URL http(s) por `http://127.0.0.1:<porta>` de um proxy reverso dinâmico (respeitando a lista de exclusões).
3. `ProxyLifecycleManager.initialize(yaml)` cria o singleton.
4. `startConfigProxy(21123)` sobe o `ConfigProxyServer`.
5. `startTunnelProxies()` sobe um `TunnelProxyServer` por entrada do mapa de portas LCDS.
6. GUI Swing (`RequestVisualizerFrame`) é aberta.
7. `RiotClientLauncher.launch(21123)` mata os processos Riot/League e relança `RiotClientServices.exe` com `--client-config-url=http://127.0.0.1:21123` e `--launch-product=league_of_legends`.
8. Espera `exit`/`quit` no stdin; se não houver console, aguarda indefinidamente (fechar a janela encerra).
9. Shutdown hook + `finally` chamam `ProxyLifecycleManager.close()`, que fecha tudo e **restaura o `system.yaml`**.

## ConfigProxyServer (porta 21123)

- Encaminha cada requisição para `https://clientconfig.rpg.riotgames.com` + path.
- Se a resposta for JSON: `modifyConfigJson` percorre recursivamente (objetos e arrays) e remapeia chaves `*lcds_host`/`*lcds_port` para o túnel local; depois `UrlRewriter.rewriteUrls` troca todas as URLs restantes por proxies locais.
- Usa `HttpProxySupport` para montar o request upstream, descomprimir gzip e enviar a resposta.

## HttpReverseProxyServer (dinâmico, 1 por host)

- Criado sob demanda por `ProxyLifecycleManager.getOrCreateProxyPort(hostUrl)` na porta `0` (SO escolhe uma livre; sem corrida de check-then-bind).
- Força **HTTP/1.1** para casar com o cliente.
- `cleanSetCookieHeader` remove `Domain=` e `Secure` dos `Set-Cookie`, para o cliente guardar o cookie em `127.0.0.1` e reenviar.
- Debug de auth: quando o host contém `authenticate` **e** a flag `--debug-auth` está ligada, imprime headers de entrada/saída e o corpo — **mascarados** por `proxy/AuthLog` (tokens/senhas redigidos). Desligado por padrão. O preview de resposta JSON é sempre mascarado. Ver CLAUDE.md.
- **Match & Replace:** antes de encaminhar, chama `MatchReplaceEngine.applyRequest` (reescreve `targetUrl`, muta os headers do `exchange` e o corpo); depois do `decodeBody`, copia os headers da resposta para um mapa case-insensitive e chama `applyResponse` (reescreve headers/corpo). O log registra o que foi **de fato** enviado/recebido e marca `RequestLog.matchReplaceApplied` quando alguma regra atuou.

## HttpProxySupport (compartilhado)

- `buildUpstreamRequest`: copia headers do cliente exceto os restritos pelo `HttpClient` (`host`, `content-length`, `connection`, `expect`, `upgrade`, hop-by-hop) e os de encoding; força `Accept-Encoding: gzip`.
- `decodeBody`: descomprime gzip.
- `sendResponse`: usa `-1` (sem corpo) para HEAD/204/304/1xx/corpo vazio — `0` significaria "chunked".
- `isSkippedResponseHeader`: remove `content-length`/`transfer-encoding`/`content-encoding`/`connection`/`keep-alive` e pseudo-headers `:`.
- `sendBadGateway`: 502 tolerante a headers já enviados.

## UrlRewriter

- Regex acha `https?://...`; `EXCLUDED` lista hosts que não devem ser proxiados (CDN, youtube, vivox, páginas de suporte/legais, etc.).
- Para cada URL não-excluída, pega/cria um proxy local e substitui pela URL `127.0.0.1:<porta>`.

## Túnel TCP (LCDS/RTMP)

- `TunnelProxyServer` escuta em `127.0.0.1:<portaLocal>`; para cada conexão aceita, cria um `TunnelConnectionHandler` que **conecta ao host remoto dentro do handler** (com timeout de 10s), então o `accept()` nunca trava por um remoto lento.
- Porta remota vem do `lcds_port` do yaml (padrão `2099`).
- `TunnelConnectionHandler` faz pipe bidirecional em virtual threads, com half-close (`shutdownOutput`) ao fim de cada direção; registra o primeiro pacote (detecta handshake TLS). Handlers se auto-removem do set ao fechar.

## UI (`org.example.ui`)

- **Modelo/eventos:** `RequestLog` (uma requisição; campos mutáveis `volatile` pois são escritos pelos proxies e lidos pela EDT; guarda o corpo como **bytes crus** via `setRequest/ResponseBodyBytes` além da String UTF-8 best-effort, para decodificar corpos binários sem perder dados), `RequestLogManager` (singleton pub/sub, máx. 1000 logs, suporta pausa).
- **Janela principal:** `RequestVisualizerFrame` — tabela (`RequestTableModel` + `RequestTableCellRenderer`), filtro com debounce via `RequestFilter` (DSL `host:`/`path:`/`method:`/`status:`, texto livre busca em URL/headers/corpos, `-` nega), `ColumnChooser` (mostrar/ocultar/resetar colunas; notifica `onChange` para persistir), botão **"Method ▾"** com menu multi-seleção de métodos HTTP (`Set<String>` vazio = todos; combina com o filtro de texto via AND), botão **"Auth ▾"** com menu multi-seleção para isolar o fluxo de login/token — categorias (origem do Bearer ledge = `login-queue`+`session/create`, tokens/JWT, headers de auth, Set-Cookie, host de login/RSO, entitlements) combinam com **OU** entre si e são ANDadas ao resto; `authMatcher` mapeia cada categoria para flags/host, sem tocar no campo de texto, menu de contexto (Send to Repeater, copiar URL/cURL/body/headers), pausar e auto-scroll.
- **Preferências (`Settings`):** persiste as últimas configurações da toolbar — colunas ocultas, auto-scroll, only-flagged e métodos selecionados — num `settings.properties` em `~/.league-of-legends-mitm/`. Singleton `getInstance()` (gancho de teste `useForTests(File)`); cada setter grava na hora e todo I/O é best-effort (falha não quebra a UI). O frame carrega no boot e assina as mudanças (checkboxes, menu de método, `ColumnChooser.setOnChange`).
- **Detalhe:** `RequestDetailPanel` — host em destaque + URL com quebra de linha, abas de corpo/headers, busca Ctrl+F com destaque, formatação de corpo em cache (médios formatados em background). Cada aba (response body, request body, headers) tem um botão flutuante **⧉** no canto superior direito (`copyableArea`/`createCopyButton`) que copia o conteúdo **completo** (via `fullBody`, não o texto truncado da exibição) para o clipboard, com feedback "✓". **Corpos grandes:** acima de ~1 MB não são pretty-printed (estoura CPU/memória) e a exibição é **truncada** em ~200 KB (`MAX_RENDER_CHARS`) — o layout do `JTextArea` roda na EDT e travaria o app inteiro; o conteúdo completo sai pelo "Copy response/request body" do menu de contexto. **Corpos binários** (protobuf, comprimidos, telemetria): `BodyDecoder.isBinary` detecta e `BodyDecoder.decode` tenta gzip/zlib/deflate (recursivo) e protobuf sem schema (`ProtobufDecoder` — campo/tipo/valor, aninhado), caindo em hex dump; a exibição ganha um banner `⬢ corpo binário — <tipo>` indicando o que foi decodificado.
- **Repeater:** `HttpSender` (envia 1 request editado; **não segue redirects**; descarta e reporta headers restritos; decodifica gzip), `RepeaterPanel` (editar método/URL/headers/body e ver resposta; quebra de linha ligada; corpo JSON é **pretty-printed ao carregar**, com botões **Format JSON** / **Minify** / **Raw** — este último restaura o corpo original exato, já que `org.json` reordena chaves), `RepeaterFrame` (abas fecháveis).
- **Triagem (destaque):** `RequestFlags` calcula flags de bug bounty por requisição (AUTH/COOKIE/TOKEN/ID) a partir de headers, URL e corpos; `RequestLog.getFlags()` cacheia (invalida ao chegar a resposta). A coluna "Flags" renderiza letras coloridas (`RequestFlags.html/tooltip`, conteúdo fixo e seguro), e `RequestFilter` aceita `flag:...`.
- **Triagem (dedup):** `EndpointKey` normaliza o path (UUID/número/hex longo → `{id}`, query descartada) e define a identidade de um endpoint; `EndpointTableModel` agrega por `EndpointKey` (contador, último status, flags OR); `EndpointsFrame` é uma janela que escuta o log ao vivo e, no duplo-clique, pede à janela principal para filtrar (`method:`/`host:`/prefixo estático).
- **Match & Replace:** `proxy/MatchReplaceRule` é uma regra (alvo REQUEST/RESPONSE × URL/HEADER/BODY, match literal/regex, filtro por host, `enabled` volátil, Pattern compilado sob demanda); `proxy/MatchReplaceEngine` é o singleton que guarda as regras (`CopyOnWriteArrayList`, pub/sub) e as aplica no `HttpReverseProxyServer`. UI: `ui/MatchReplaceFrame` (add/edit/remover/ordenar; ordem = ordem de aplicação), `MatchReplaceTableModel`, `MatchReplaceCellRenderer`, `MatchReplaceRuleDialog`.
- **Logs / exportação:** `SessionLogger` (singleton) escuta o `RequestLogManager` e grava **uma linha por request concluído** num .txt por sessão em `~/.league-of-legends-mitm/logs/mitm-log-<timestamp>.txt`, espelhando a tabela (hora · método · status · host/path · duração · tamanho · flags); escrita sincronizada e com flush por linha (sobrevive a kill), dedup por id, iniciado em `Main`. `HarExporter` exporta tudo que foi capturado como **HAR 1.2** (botão **"Export HAR"** na toolbar → `JFileChooser` → escrita em background): request/response com headers e corpos (corpos binários em base64 via `content.encoding`), reimportável no Burp/DevTools e útil como evidência de report.
- **Apoio:** `Theme` (cores/fontes/formatação, `hex()`), `CurlBuilder`, `BodyFormatter`, `BodyDecoder` (detecção de binário + gzip/zlib/deflate + hex dump), `ProtobufDecoder` (protobuf sem schema), `SimpleDocumentListener`, `UndoSupport` (instala undo/redo — Ctrl+Z / Ctrl+Y / Ctrl+Shift+Z — em campos editáveis; Swing não tem undo por padrão; agrupa edições próximas no tempo para um Ctrl+Z desfazer a rajada inteira; instalar **depois** do `setText` inicial).

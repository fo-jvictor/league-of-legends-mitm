# Roadmap

Estado das features e backlog, com foco em bug bounty nos serviços da Riot. Atualize ao concluir ou planejar algo.

## Pronto

- Proxy ClientConfig + proxies HTTP reversos dinâmicos + túneis TCP (LCDS).
- Reescrita/restauração do `system.yaml`; launcher do Riot Client.
- Correções de proxy: virtual threads (concorrência), gzip/`Content-Length` corretos, headers restritos filtrados, porta remota do túnel vinda do yaml, conexão remota no handler (não trava o accept).
- GUI: tabela ordenável com duração/tamanho, filtro avançado (`host:`/`path:`/`method:`/`status:` + texto livre), busca Ctrl+F no corpo, menu de copiar (URL/cURL/body/headers), pausar captura, auto-scroll, mostrar/ocultar colunas, host em destaque + URL com quebra.
- **Repeater:** reenviar requisição editada (método/URL/headers/body), sem seguir redirects, com gzip e quebra de linha. Abas fecháveis.
- **Triagem (destaque):** coluna "Flags" marca automaticamente requests com auth (`A`), `Set-Cookie` (`C`), token/JWT (`T`) e IDs/UUID (`#`); filtro `flag:auth|cookie|token|id|any|none` e checkbox "Only flagged". Lógica em `ui/RequestFlags`.
- **Triagem (dedup):** janela **Endpoints** (botão na toolbar) agrega por endpoint normalizado (método + host + path com UUID/número → `{id}`) com contador, status/flags; duplo-clique filtra a janela principal naquele endpoint. Classes `ui/EndpointKey`, `ui/EndpointTableModel`, `ui/EndpointsFrame`.
- **Decodificação de corpo binário:** corpos não-texto (protobuf, gzip/zlib/deflate, telemetria) são detectados e decodificados no painel de detalhe — descompressão recursiva + decoder protobuf sem schema (campo/tipo/valor) + hex dump, com banner indicando o tipo. `RequestLog` passou a guardar os bytes crus. Classes `ui/BodyDecoder` e `ui/ProtobufDecoder`.
- **Logs de sessão + export HAR:** `SessionLogger` grava um .txt corrido (uma linha por request, estilo tabela) em `~/.league-of-legends-mitm/logs/` a cada execução; botão **"Export HAR"** exporta toda a captura em HAR 1.2 (headers + corpos, binário em base64), reimportável no Burp/DevTools e útil como evidência. Classes `ui/SessionLogger` e `ui/HarExporter`. (O *import* de HAR continua na lista de próximas.)
- **Match & Replace:** janela **Match & Replace** (botão na toolbar) com regras aplicadas pelo proxy em tempo real: reescreve URL, headers (set/remover) e corpo do **request**, e headers/corpo da **response**. Match literal ou regex (com `$1` na substituição), filtro opcional por host, liga/desliga por regra. Requests/responses modificados ganham marca `✎ Match & Replace` no painel de detalhe. Lógica em `proxy/MatchReplaceRule` + `proxy/MatchReplaceEngine`; UI em `ui/MatchReplaceFrame`/`MatchReplaceTableModel`/`MatchReplaceCellRenderer`/`MatchReplaceRuleDialog`.

## Próximas (ordem sugerida para bug bounty)

1. **Busca e histórico no Repeater** — Ctrl+F na resposta; histórico de envios por aba.
2. **Breakpoints / interceptar** — pausar request/resposta que casa com regra, editar e liberar.
3. **Escopo (scope)** — lista de hosts in-scope do programa; fora do escopo fica cinza ou não é capturado.
4. **Carregar sessão** — *importar* um HAR de volta para a tabela (o **export** já está pronto, ver abaixo). Falta o lado de leitura/replay.
5. **Aba de conexões TCP** — metadados dos túneis LCDS (baixa prioridade: conteúdo é binário/TLS).

## Dívidas técnicas

- Logs de credenciais em runtime: repositório é privado; manter privado. Mascarar só se um dia for público.
- Gerar jar executável (shade/assembly com `Main-Class`) e/ou plugin `exec`.

## Feito (antes dívida técnica)

- **Testes automatizados (JUnit 5):** `SystemYamlManager` (rewrite/restore + recuperação de backup obsoleto), `HttpReverseProxyServer.cleanSetCookieHeader`, `UrlRewriter.isExcluded`/`rewriteUrls`, `RequestFilter`. Em `src/test/java`; rodam no IntelliJ ou `mvn test`.
- **Recuperação do `system.yaml`:** `Main --restore` restaura o backup sem subir proxies/GUI nem relançar o cliente; `restore-system-yaml.bat` na raiz é o atalho. (A reescrita normal já restaura um backup obsoleto antes de reescrever.)

# Roadmap

Estado das features e backlog, com foco em bug bounty nos serviços da Riot. Atualize ao concluir ou planejar algo.

## Pronto

- Proxy ClientConfig + proxies HTTP reversos dinâmicos + túneis TCP (LCDS).
- Reescrita/restauração do `system.yaml`; launcher do Riot Client.
- Correções de proxy: virtual threads (concorrência), gzip/`Content-Length` corretos, headers restritos filtrados, porta remota do túnel vinda do yaml, conexão remota no handler (não trava o accept).
- GUI: tabela ordenável com duração/tamanho, filtro avançado (`host:`/`path:`/`method:`/`status:` + texto livre), busca Ctrl+F no corpo, menu de copiar (URL/cURL/body/headers), pausar captura, auto-scroll, mostrar/ocultar colunas, host em destaque + URL com quebra.
- **Repeater:** reenviar requisição editada (método/URL/headers/body), sem seguir redirects, com gzip e quebra de linha. Abas fecháveis.
- **Triagem (destaque):** coluna "Flags" marca automaticamente requests com auth (`A`), `Set-Cookie` (`C`), token/JWT (`T`) e IDs/UUID (`#`); filtro `flag:auth|cookie|token|id|any|none` e checkbox "Only flagged". Lógica em `ui/RequestFlags`.

## Próximas (ordem sugerida para bug bounty)

1. **Triagem — deduplicar** (parte restante): agrupar requests por endpoint (host+método+path normalizado, com UUID/número virando `{id}`) com contador, para colapsar os N requests iguais numa linha. (A parte de destaque já está pronta, acima.)
2. **Match & Replace** — regras no proxy em tempo real (ex.: trocar `summonerId: X`→`Y`, remover um header) para testar IDOR/authz em escala sem editar um a um.
3. **Busca e histórico no Repeater** — Ctrl+F na resposta; histórico de envios por aba.
4. **Breakpoints / interceptar** — pausar request/resposta que casa com regra, editar e liberar.
5. **Escopo (scope)** — lista de hosts in-scope do programa; fora do escopo fica cinza ou não é capturado.
6. **Salvar/carregar sessão** — exportar/importar captura (HAR ou JSON) para análise posterior e evidência de report.
7. **Mapa de endpoints** — árvore host → path → método da superfície de ataque.
8. **Aba de conexões TCP** — metadados dos túneis LCDS (baixa prioridade: conteúdo é binário/TLS).

## Dívidas técnicas

- Logs de credenciais em runtime: repositório é privado; manter privado. Mascarar só se um dia for público.
- Gerar jar executável (shade/assembly com `Main-Class`) e/ou plugin `exec`.
- Sem testes automatizados; candidatos: reescrita do yaml, `cleanSetCookieHeader`, `UrlRewriter.isExcluded`, `RequestFilter`.
- Recuperação do `system.yaml` quando o processo é morto à força (ex.: um `.bat` ou flag `--restore`).

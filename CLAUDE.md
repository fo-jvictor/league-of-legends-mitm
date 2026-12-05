# CLAUDE.md

Guia para desenvolvimento assistido por IA deste projeto. Mantenha este arquivo **curto** — ele é lido em toda sessão. Detalhes profundos vão em `docs/`.

## O que é

Proxy MITM (man-in-the-middle) para o cliente do League of Legends / Riot Client, em **Java 21 + Swing**. Ele intercepta o tráfego HTTP e TCP do cliente redirecionando tudo para `127.0.0.1`, mostra as requisições numa GUI e permite reenviá-las editadas (Repeater). Objetivo do autor: **pesquisa de bug bounty autorizada** nos serviços da Riot.

## Como funciona (resumo)

1. Acha e faz backup do `system.yaml` do LoL, reescreve os hosts LCDS e as URLs http(s) para apontarem a portas locais.
2. Sobe um **ConfigProxy** (porta `21123`) que fica entre o cliente e `clientconfig.rpg.riotgames.com` e reescreve a config JSON para rotear tudo por proxies locais.
3. Sobe **proxies HTTP reversos dinâmicos** (um por host) e **túneis TCP** (LCDS/RTMP) conforme necessário.
4. Mata os processos Riot/League e relança o Riot Client com `--client-config-url` apontando para o ConfigProxy local.
5. GUI Swing registra cada requisição; ao sair, restaura o `system.yaml` original.

Fluxo detalhado e mapa de classes: veja **`docs/ARCHITECTURE.md`**.
Backlog e features de bug bounty: veja **`docs/ROADMAP.md`**.

## Build e execução

- **JDK 21** obrigatório (usa virtual threads, switch patterns). Nesta máquina: `C:\Users\jvict\.jdks\liberica-21.0.4`.
- Dependências (Maven): `snakeyaml` 2.2, `org.json` 20240303. Classe principal: `org.example.Main`.
- Build normal: pelo IntelliJ, ou `mvn compile` / `mvn package`. (Obs.: `mvn` pode não estar no PATH desta máquina; o JDK Liberica 21 está no path acima.)
- **Executar de verdade exige privilégios de administrador**: o app escreve no `system.yaml` dentro da instalação da Riot e mata/relança processos do cliente. Rodar fecha o LoL aberto.
- **Testes:** JUnit 5 em `src/test/java` — rode pelo IntelliJ ou `mvn test`. Alvos: reescrita do yaml, `cleanSetCookieHeader`, `UrlRewriter`, `RequestFilter` (puros, não sobem proxies).
- **Recuperação:** se o app foi morto à força e o LoL parou de conectar, `Main --restore` (ou `restore-system-yaml.bat`) devolve o `system.yaml` original a partir do backup, sem subir nada.
- Não há plugin `exec` nem jar executável configurado ainda (ver ROADMAP).

## Convenções

- Concorrência com **virtual threads** (`Executors.newVirtualThreadPerTaskExecutor()`), não pools fixos.
- Lógica HTTP compartilhada fica em `proxy/HttpProxySupport` e `proxy/UrlRewriter`; não duplique.
- Cores e fontes da UI só em `ui/Theme`; não hardcode `Color` novo nas telas.
- Proxies descomprimem gzip e removem `Content-Encoding`/`Content-Length` antes de repassar.
- O **Repeater não segue redirects** (ver o 3xx é o ponto); os proxies seguem `NORMAL`.

## Pegadinhas / decisões importantes

- **Log de auth é desligado por padrão.** O dump verboso de headers/corpo de login (`HttpReverseProxyServer`, host contendo `authenticate`) só roda com a flag `--debug-auth` (ou `-Dauth.debug=true`); mesmo ligado, tokens/credenciais passam por `proxy/AuthLog` e saem **mascarados** no stdout. O preview de resposta JSON também é sempre mascarado (os endpoints de token devolvem `access_token`/`id_token` ali). A GUI continua mostrando o corpo completo localmente — o mascaramento protege só o console (que pode ir parar em print/terminal compartilhado). Nunca há segredos commitados no código; a captura de runtime (logs `.txt`/`.har`) fica em `~/.league-of-legends-mitm/`, fora do repo.
- **`system.yaml` pode ficar modificado** se o processo for morto à força (taskkill/crash) antes do shutdown hook. O backup fica em `system.yaml.backup` ao lado dele; na próxima execução ele é restaurado antes de reescrever. Para restaurar na hora, sem subir o app: `Main --restore` / `restore-system-yaml.bat`.
- Mantenha os testes/validações em servidores locais falsos (localhost), nunca batendo nos servidores reais da Riot sem necessidade.

## Trabalhando com IA

- Ao mudar a arquitetura (novo proxy, novo fluxo, nova tela), **atualize `docs/ARCHITECTURE.md`** e, se mudar build/convenção/pegadinha, este arquivo.
- Ao concluir ou planejar uma feature, atualize `docs/ROADMAP.md`.
- Bug bounty: manter-se nos alvos e regras do programa da Riot (HackerOne); registrar os passos; não degradar o serviço de outros jogadores.

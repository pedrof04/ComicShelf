# ComicShelf

Leitor de comics para tablets Android; app Linux planeada. Versão Android completa (leitor, biblioteca, NAS, acabamentos). Trabalhar por etapas pequenas; parar no fim de cada uma para teste no aparelho.

## Decisões
- Kotlin + Jetpack Compose. `minSdk` 33; só ABI `arm64-v8a`, `targetSdk` 37, `compileSdk` 37.2 (exigido pelo libarchive 1.1.7).
- AGP 9 com Kotlin integrado (não aplicar `org.jetbrains.kotlin.android`); só o plugin `kotlin.plugin.compose`.
- Versões em `gradle/libs.versions.toml`. Antes de mudar uma, confirmar a mais recente e a licença; nunca de memória.
- CBZ: Commons Compress sobre `SeekableByteChannel`. CBR/CBT/CB7: libarchive (`zhanghai/libarchive-android`), lê RAR5; extrai páginas para a cache em segundo plano. PDF: `PdfRenderer` (`PdfComic`, desenha em vez de descodificar; `PageSource` esconde a diferença no leitor).
- Formato detetado pelos primeiros bytes (`ArchiveFormat.detect`), nunca pela extensão.
- NAS: smbj com `BCSecurityProvider` (evita conflito com o BouncyCastle do Android). Só leitura. `ACCESS_LOCAL_NETWORK` pedida só ao testar/adicionar NAS.
- NAS (Fase 3): `SmbSession` só abre ficheiros com GENERIC_READ/FILE_OPEN. Indexação lê por acesso direto (CBZ pelo canal SMB; CBR/CB7 com callbacks de leitura do libarchive), só até à capa e ao ComicInfo.xml; PDF transfere-se para um temporário. NAS desligada → mantém-se o índice (modo offline).
- smbj com `withEncryptData(true)` (obrigatório): há servidores Samba que exigem encriptação SMB3 e sem ela recusam a sessão com STATUS_ACCESS_DENIED. Endereço aceita `smb://servidor/partilha/pasta` e `\\servidor\partilha` (`SmbAddress`).
- Palavra-passe da NAS cifrada com AES-GCM do Android Keystore (`SecretStore`); só se guarda a NAS depois de um teste com sucesso.
- Cópias da NAS em `noBackupFilesDir/downloads` (tabela `downloads`): tocar num comic remoto transfere e abre (não fixado); "Transferir"/"Transferir coleção" (WorkManager) fixam. Limite configurável (5 GB por omissão); apagam-se primeiro as abertas há mais tempo, nunca as fixadas. Ordem para abrir: pasta do tablet > cópia > NAS.
- Comic identifica-se pelo conteúdo (fingerprint), não pelo caminho. Progresso com `updatedAt` (UTC) e `deviceId`.
- `core/model` (e mais tarde `core/library`) sem Android, para a futura app Linux.
- Page curl: **decidido o renderizador próprio** (`OWN`: drawBitmapMesh, cilindro, roda na lombada com verso real). A biblioteca `pagecurl` foi removida. Modos: Papel / Deslizar / Sem animação; "reduzir animações" do sistema força Sem animação.
- Medido num tablet de gama média: CBZ abre de imediato; CBR ~1,5 s na 1.ª abertura (extração), instantâneo da 2.ª vez (cache).
- Texturas descodificadas ao tamanho do ecrã; só se guardam as páginas perto da atual. Com zoom, descodifica-se só a região visível (`BitmapRegionDecoder`).
- Progresso em Room (`core/data`), por fingerprint, guardado a cada página. Esquemas em `core/data/schemas` (versionados; nunca migração destrutiva).
- Biblioteca: fontes (pasta SAF com permissão persistente, só leitura) → indexação incremental no WorkManager (`IndexWorker`; só lê ficheiros novos/alterados por tamanho+data) → capas JPEG de 400 px em `filesDir/covers/<fingerprint>.jpg`.
- Agrupamento calculado em memória a partir das linhas da BD (`SeriesGrouping`), não há tabela de séries. **Decisão: uma subpasta = uma coleção** (nome da coleção = nome da pasta), acima do ComicInfo.xml e do nome do ficheiro; só a correção manual passa à frente. Ficheiros soltos na raiz da fonte agrupam-se pelo nome (ComicInfo.xml > nome): aí o ano só entra no nome quando é preciso separar volumes; `v5` explícito separa sempre.
- Parser de nomes genérico (convenções ComicRack/Mylar), sem lista de nomes do utilizador; ao mudar regras, aumentar `LibraryIndexer.PARSER_VERSION` (reprocessa os nomes guardados sem abrir ficheiros).
- Coleções afixadas (`PinnedShelves`, prefs "library"): aparecem abaixo de "Continuar a ler", pela ordem em que foram afixadas; guarda-se chave + nome, para sobreviver à mudança da pasta para a NAS.
- Contraste automático (Fase 4): interruptor nos controlos do leitor; `AutoContrastSource` estica os níveis por página (percentis 0,5/99,5 %, com limites para não estragar arte escura/clara de propósito; `Levels`).
- Tema: Do sistema / Claro / Escuro (`AppTheme`, prefs "app"); a barra da biblioteca e o leitor são sempre escuros. Cores da biblioteca vêm do `MaterialTheme.colorScheme`, nunca fixas.
- Cópia de segurança: JSON `comicshelf-backup` v1 com progresso e correções (por fingerprint); ao importar fica o mais recente por `updatedAt` (`Merge`). Base para a futura sincronização com Linux.
- Cache de páginas extraídas (`PageCache`): vários comics até ao limite (2 GB por omissão: um comic de 400 páginas ocupa ~600 MB extraído), apaga primeiro os abertos há mais tempo. O limite aplica-se ao abrir, no fim da extração, ao fechar e ao abrir as definições; um comic aberto nunca é apagado (`acquire`/`release`).
- Ícone adaptativo em vetor (página com vinhetas e canto a virar) + versão monocromática.
- Painéis e menus sobre o conteúdo com cantos arredondados (14 dp).
- Letra dos títulos: Barlow Condensed SemiBold (OFL, licença em `app/src/main/assets/licencas`).
- Release com R8 (`-dontobfuscate`); regras de cada biblioteca nos `consumer-rules.pro` dos módulos core.

## Módulos
`app` · `core/model` e `core/library` (Kotlin puro) · `core/archive` · `core/source` · `core/data` · `feature/library` · `feature/reader`.

## Build
Os APK oficiais saem do GitHub Actions (`.github/workflows/android.yml`).
- Push para `main` (exceto só `.md`, `docs/` ou `LICENSE`) ou `workflow_dispatch` → testes + lint → APK de release assinado → Release `v0.0.<versionCode>` com o `.apk`.
- `versionCode` = `github.run_number` + 12 (as versões 1 a 12 saíram de outro repositório; nunca baixar); `versionName` = `comicshelf.versionBase` (`gradle.properties`) + `.` + `versionCode`.
- Segredos: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Sem eles o build falha; nunca assinar com outra chave.
- Depois de cada push: `gh run watch` até acabar; corrigir se falhar; só então pedir teste, indicando a versão.

Comandos (localmente precisam de `ANDROID_HOME` e de um JDK 17+ com `javac`):
```
./gradlew test lint            # testes unitários e lint
./gradlew assembleDebug        # APK de debug
./gradlew assembleRelease      # precisa de SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD
gh run watch                   # acompanhar o build no GitHub
gh workflow run android.yml    # build manual
```

## Regras
- Nunca apagar, mover ou alterar os comics do utilizador; a app nunca escreve na NAS.
- Sem telemetria nem internet; só rede local.
- Nada de comics reais, capas, endereços da NAS ou credenciais no repositório; testes geram os seus ficheiros.
- `*.jks`/`*.keystore` estão no `.gitignore`. A chave nunca vai para o repo, logs ou artefactos.
- Textos da interface em português de Portugal, em `strings.xml`.
- `README.md` em inglês; os nomes dos botões ficam como aparecem na app, com a tradução ao lado.
- Repositório público: nada de emails, nomes, aparelhos, servidores ou caminhos pessoais em ficheiros, commits ou releases. Commits com o email `noreply` do GitHub.
- Se uma decisão se revelar errada: explicar e propor alternativa antes de mudar.

<p align="center">
  <img src="docs/icon.png" alt="Ícone do ComicShelf" width="128" height="128">
</p>

<h1 align="center">ComicShelf</h1>

<p align="center">
  Leitor de comics para tablets Android: pasta do tablet ou NAS, coleções arrumadas e páginas que viram como papel.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose">
  <img src="https://img.shields.io/badge/Android%2013+-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 13+">
  <img src="https://img.shields.io/badge/Room-003B57?style=for-the-badge&logo=sqlite&logoColor=white" alt="Room (SQLite)">
  <img src="https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white" alt="Gradle">
  <img src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions">
  <img src="https://img.shields.io/badge/SMB-NAS-555555?style=for-the-badge&logo=files&logoColor=white" alt="SMB / NAS">
  <img src="https://img.shields.io/badge/Licen%C3%A7a-MIT-D9452B?style=for-the-badge" alt="Licença MIT">
</p>

Leitor de comics para tablets Android. Lê a coleção a partir de uma pasta do tablet ou de uma NAS (SMB), organiza-a por coleções e vira as páginas com uma animação de papel feita de raiz.

Sem contas, sem anúncios, sem telemetria: a app só fala com a rede local (ou a NAS por VPN) e **nunca altera, move nem apaga os teus comics**.

## Funcionalidades

**Leitor**
- CBZ, CBR (incluindo RAR5), CB7, CBT e PDF. O formato é detetado pelo conteúdo do ficheiro, não pela extensão.
- Uma página na vertical; duas na horizontal, com a capa sozinha e as páginas duplas digitalizadas a ocupar o ecrã inteiro.
- Virar a página como papel: a folha dobra-se sob o dedo e, a duas páginas, roda na lombada com o verso real. Também há os modos Deslizar e Sem animação, e a opção "reduzir animações" do sistema é respeitada.
- Zoom até 5× com pinça ou duplo toque. Com zoom, só é descodificada a zona visível, em alta resolução.
- Contraste automático para digitalizações desbotadas.
- Progresso guardado a cada página. O ecrã não se apaga durante a leitura, e no fim de um comic é sugerido o número seguinte da coleção.

**Biblioteca**
- Cada subpasta é uma coleção, com uma linha e scroll horizontal próprio. Os ficheiros soltos agrupam-se pelo nome (convenções ComicRack/Mylar) e pelo `ComicInfo.xml`.
- Podes afixar coleções no topo, logo abaixo de "Continuar a ler".
- "Continuar a ler", vista A-Z, pesquisa e coleção completa em grelha.
- Na capa: não lido, em curso (barra fina), lido ou só na NAS.
- Com um toque longo marcas como lido ou não lido, transferes, removes a cópia ou corriges a série e o número à mão.
- A indexação é incremental, em segundo plano: só são lidos os ficheiros novos ou alterados.
- Tema claro, escuro ou do sistema.

**NAS (SMB2/SMB3)**
- Só leitura. Suporta encriptação SMB3 e funciona por Tailscale ou outra VPN.
- A palavra-passe fica cifrada com o Android Keystore.
- A NAS é indexada sem transferir os ficheiros: só se lê o necessário para a capa e os metadados.
- Tocar num comic da NAS transfere-o e abre-o. "Transferir coleção" serve para levar séries em viagem.
- As cópias ficam numa cache com limite configurável. As fixadas à mão nunca são apagadas.
- Funciona sem rede: o índice e as capas ficam no tablet.

**Os teus dados**
- Cada comic é identificado pelo conteúdo (fingerprint), não pelo caminho. Assim o progresso não se perde quando o ficheiro passa do tablet para a NAS, e o mesmo comic em dois sítios aparece uma só vez.
- Podes exportar e importar o progresso e as correções num JSON com versão. Ao importar, fica sempre o registo mais recente de cada comic.

## Instalar

Os APK assinados saem do GitHub Actions e ficam nas [Releases](../../releases). Descarrega o `ComicShelf-<versão>.apk` mais recente no tablet e instala-o por cima da versão anterior. O progresso mantém-se.

Requisitos: Android 13 (API 33) ou mais recente, processador ARM 64 bits.

> **Porque é que as versões começam na 0.0.13?** O ComicShelf nasceu num repositório privado, onde saíram as versões 0.0.1 a 0.0.12. Por isso o histórico de commits e os APK anteriores não estão aqui. A numeração e a chave de assinatura são as mesmas.

## Primeiros passos

1. Ao abrir, escolhe a pasta do tablet onde tens os comics. A app só pede permissão de leitura.
2. Para juntar uma NAS, abre o menu ☁ → **NAS / pasta partilhada (SMB)**:
   - no endereço podes pôr `192.168.1.20`, `smb://servidor/partilha/pasta` ou `\\servidor\partilha`;
   - carrega em **Testar ligação**;
   - quando o teste passar, carrega em **Adicionar**.
3. Em 🔧 Definições encontras o tema, a cópia de segurança, os limites das caches, a reindexação e o registo de erros.

Se algo falhar, usa 🔧 → **Partilhar registo de erros**. O ficheiro inclui o aparelho, a versão e as falhas, nunca palavras-passe. Nada é enviado sem carregares nesse botão.

## Compilar

O build oficial corre no GitHub Actions (`.github/workflows/android.yml`):

- Um push para `main` (exceto alterações só em `.md`, `docs/` ou `LICENSE`) ou `workflow_dispatch` corre os testes e o lint, gera o APK de release assinado e publica a Release `v0.0.<versionCode>`.
- `versionCode` = número da execução + 12 (as 12 primeiras versões saíram de outro repositório); `versionName` = `comicshelf.versionBase` (em `gradle.properties`) + `.` + `versionCode`.
- A assinatura usa os segredos `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` e `KEY_PASSWORD`. Sem eles o build falha com uma mensagem clara: nunca assina com outra chave.

Localmente precisas de um JDK 17+ e do Android SDK (`ANDROID_HOME`):

```sh
./gradlew test lint        # testes unitários e lint
./gradlew assembleDebug    # APK de debug
# release: SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS e SIGNING_KEY_PASSWORD no ambiente
./gradlew assembleRelease
```

## Estrutura

| Módulo | Conteúdo |
|---|---|
| `app` | Atividade, navegação, tema e definições |
| `core/model` | Modelo puro em Kotlin: formatos, fingerprint, ordenação natural, endereços SMB |
| `core/library` | Kotlin puro: parser de nomes, números e agrupamento por coleção |
| `core/archive` | Abrir comics: CBZ, CBR/CB7/CBT, PDF, capas e cache de páginas |
| `core/source` | Fontes: pasta do tablet (SAF) e SMB, só leitura |
| `core/data` | Room, indexação (WorkManager), progresso, transferências e cópia de segurança |
| `feature/library` | Biblioteca, menu de ligações e formulário da NAS |
| `feature/reader` | Leitor, animação de página, zoom e contraste automático |

`core/model` e `core/library` não dependem do Android, para poderem ser reaproveitados numa futura app Linux.

Tecnologias: Kotlin, Jetpack Compose, Room, WorkManager, [Apache Commons Compress](https://commons.apache.org/proper/commons-compress/) (CBZ), [libarchive-android](https://github.com/zhanghai/libarchive-android) (CBR/CB7/CBT), [smbj](https://github.com/hierynomus/smbj) (SMB) e `PdfRenderer` (PDF).

As decisões técnicas estão resumidas em [`CLAUDE.md`](CLAUDE.md).

## Licença

[MIT](LICENSE). As bibliotecas usadas mantêm as suas licenças (Apache 2.0, BSD e MIT), e a letra usa a SIL Open Font License.

## Créditos

- Letra dos títulos: [Barlow Condensed](https://github.com/jpt/barlow), SIL Open Font License 1.1. A licença está em `app/src/main/assets/licencas`.
- Ícones da app desenhados para o projeto.

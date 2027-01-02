# Self-Host Worlds

Mod Fabric para **Minecraft 1.21.1, 26.2, 26.3, 26.4 e 26.4.1** que adiciona o botão **Self-Host Worlds** ao menu inicial.

O mundo fica guardado no Google Drive. Ao clicar em **Jogar**:

- se alguém já está com o mundo aberto, você entra no jogo dessa pessoa pelo Radmin VPN;
- se ninguém está jogando, o mod baixa a versão mais nova, abre o mundo e libera para os amigos;
- se alguém está abrindo ou salvando, você espera e entra (ou hospeda) assim que der.

Quando quem hospeda sai, o mundo é enviado ao Drive e os outros são desconectados. Basta outra pessoa clicar em **Jogar** para continuar.

O mod está em português e inglês e segue o idioma escolhido no Minecraft; nos outros idiomas, aparece em inglês.

## Instalar (todo mundo)

1. Minecraft com Fabric Loader 0.20.1 ou mais novo. **O grupo inteiro precisa usar a mesma versão do jogo.**
2. Na pasta `mods`: a [Fabric API](https://modrinth.com/mod/fabric-api) da sua versão e o jar correspondente:

   | Minecraft | Arquivo |
   |---|---|
   | 26.4 e 26.4.1 | `selfhost-worlds-0.1.0+26.4.jar` |
   | 26.3 | `selfhost-worlds-0.1.0+26.3.jar` |
   | 26.2 | `selfhost-worlds-0.1.0+26.2.jar` |
   | 1.21.1 | `selfhost-worlds-0.1.0+1.21.1.jar` |

3. Radmin VPN ligado, com todos na mesma rede.
4. Se o Firewall do Windows perguntar sobre o Java, permita em redes privadas **e públicas**.

## Criar a credencial do Google (só quem compartilha o mundo, uma vez)

1. Abra <https://console.cloud.google.com> e crie um projeto.
2. Em **APIs e serviços > Biblioteca**, ative a **Google Drive API**.
3. Em **Google Auth Platform** (tela de consentimento OAuth), preencha o nome do app e o e-mail, com público **Externo**.
4. Em **Público-alvo**, clique em **Publicar app**. Se ele ficar em "Teste", o login de todos expira a cada 7 dias.
5. Em **Clientes**, crie um cliente do tipo **App para computador** e copie o **ID do cliente** e a **chave secreta**.
6. No jogo: **Self-Host Worlds > Compartilhar mundo**, cole os dois valores e entre com sua conta.

O Google vai avisar que o app não foi verificado. É esperado, porque a credencial é sua: **Avançado > Acessar**. Marque a caixa de acesso ao Drive.

## Compartilhar e convidar

O canto superior esquerdo mostra se o Google está conectado; passe o mouse em **Conta Google** para ver o e-mail. Cada mundo da lista tem seus próprios botões.

1. **Compartilhar mundo**: escolha um mundo do Um jogador. O original não é alterado; o mod usa uma cópia.
2. **Convidar**: o código é copiado sozinho. Mande ao amigo, digite o e-mail Google dele e clique em **Liberar acesso**.
3. O amigo clica em **Usar convite**, cola o código e entra com essa conta Google.

Para tirar o acesso de alguém, remova a pessoa do compartilhamento da pasta do mundo no Drive.

## Mensagens

Cada mundo tem um botão **Mensagens** na lista, com o número de mensagens novas. Dá para deixar um recado para um amigo mesmo sem ninguém jogando: ele recebe quando abrir o mod ou o mundo.

- Clique em **Escrever** e digite o **nome do amigo no Minecraft** e o texto (até 500 letras). Quem enviou vê se a mensagem já foi lida.
- Dentro do mundo, o chat avisa quando chega mensagem nova (o mod confere a cada minuto). Para ler e responder: **Esc > Mensagens**.
- **Apagar** remove a mensagem para os dois.
- As mensagens ficam na pasta do mundo no Drive e não são secretas: quem tem acesso ao mundo consegue encontrá-las.
- Todos precisam de uma versão do mod que tenha mensagens.

## Como fica no Drive

```
Self-Host Worlds/
└── 9f2c.../              um mundo; o nome é um hash e só esta pasta é compartilhada
    ├── manifest.json     nome do mundo, versão atual, quem salvou e lista de backups
    ├── mundo-00012.zip   versão atual
    ├── backup/           pelo menos as 3 versões anteriores
    └── mensagens/        mensagens entre os jogadores; criada na primeira
```

O `manifest.json` serve para consulta: editar não muda o que o mod abre. Mundos criados antes dessa organização são movidos sozinhos na próxima vez que o dono salvar.
Para descobrir qual pasta é de qual mundo, abra o `manifest.json` dela.

## Se algo der errado

- **Queda de luz, internet ou jogo:** o progresso continua no PC de quem hospedava. O mod tenta enviar de novo 3 vezes; se não der, ao abrir o mod use **Enviar progresso** ou **Jogar**. Enquanto isso, os amigos veem um aviso antes de abrir uma versão antiga.
- **Duas pessoas com progresso diferente:** nada é sobrescrito. Vale a versão que já está no Drive, e a outra vai para o Um jogador com o nome `<mundo> (não enviado)`.
- **Voltar no tempo:** ao fechar o mundo, quem hospedou ganha um backup em `backups/selfhost/<mundo>`, dentro da pasta do jogo. Ficam os 5 mais novos. O Drive também guarda versões anteriores em `backup/`. Para voltar a uma delas pelo Drive, com ninguém jogando, apague o zip atual e mova o do backup para o lugar dele.
- **Abrir um backup:** crie uma pasta nova dentro de `saves` e extraia o zip nela. O mundo aparece no Um jogador.

## Trocar de versão do Minecraft

- Abrir um mundo em uma versão mais nova o converte, e quem ficou na antiga não entra mais. O mod avisa antes. A versão anterior continua em `backup/`.
- Uma versão mais antiga não abre um mundo já convertido.
- Se sobrou progresso não enviado, use **Enviar progresso** na mesma versão em que você estava jogando.

## Segurança

- O servidor abre **sem verificação de conta**: qualquer pessoa na mesma rede do Radmin ou na sua rede local pode entrar com o nome de outra. Use uma rede do Radmin com senha, só com amigos.
- O login do Google dá ao mod acesso ao Drive inteiro da pessoa e fica em `%USERPROFILE%\.selfhost-worlds\config.json`. **Nunca envie esse arquivo a ninguém.**
- O código de convite contém a credencial do app, mas não dá acesso a nenhum Drive sozinho.

## Jogadores e skins

Cada pessoa é identificada pelo **nome** no jogo, seja host ou convidado. Se alguém trocar de nome, ou mudar maiúsculas e minúsculas, vira um jogador novo.
A skin de quem tem conta original aparece para todos. Contas não originais ficam com a skin padrão.

## Desenvolver

Precisa do Java 25. O Java 21 também é necessário para testar a versão 1.21.1.

```powershell
.\gradlew build                 # testes e um jar por versão em build/libs
```

```powershell
.\gradlew :mc-1.21.1:build      # só uma versão
```

| Pasta | Conteúdo |
|---|---|
| `core/` | Drive, trava do mundo, backups e envio. Não usa nada do Minecraft |
| `minecraft/common/` | Telas e o fluxo de jogar e hospedar, iguais em todas as versões |
| `minecraft/modern/` | O que é igual em todas as 26.x |
| `minecraft/<versão>/` | O que muda: pacote `dev.selfhost.mc` (desenho, listas, funções do jogo) e mixins |

O código comum nunca chama direto algo que muda entre versões: usa `Game`, `Canvas`, `ModScreen`, `ButtonRow` e `ChoiceRow`.

Para adicionar uma versão 26.x, copie a pasta mais próxima, troque os números no `build.gradle` dela, inclua a versão em `settings.gradle` e corrija o que o compilador apontar. Depois rode o teste, porque erros nos mixins só aparecem com o jogo aberto.

`scripts/e2e.sh <versão>` (Git Bash e Node.js) abre dois Minecrafts de verdade contra um Drive falso e testa o ciclo completo. Para a 26.4.1: `scripts/e2e.sh 26.4 18080 -Pmc264=26.4.1`.

### Traduções

- **Mod:** `minecraft/common/src/main/resources/assets/selfhostworlds/lang/`, um arquivo por idioma. No código, use `Component.translatable("selfhostworlds.…")` ou `Lang.get("selfhostworlds.…")`. O teste `LangTest` falha se faltar ou sobrar um texto em algum idioma.
- **Site:** `landing-page/messages/`, com [next-intl](https://next-intl.dev). As páginas ficam em `/pt/` e `/en/`; a raiz abre o idioma do navegador ou o último escolhido.

### Publicar uma versão

Precisa do [GitHub CLI](https://cli.github.com) com login feito (`gh auth login`), da branch `master` e de tudo commitado.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\release.ps1 -DryRun
```

```powershell
powershell -ExecutionPolicy Bypass -File scripts\release.ps1
```

O primeiro comando só compila e mostra o que seria publicado. O segundo compila neste PC, pergunta, atualiza a versão em `gradle.properties`, cria a tag, envia tudo ao GitHub e publica os jars no release. No fim, se `landing-page/` ou o `pages.yml` mudou desde a última publicação do site, ele inicia o workflow `pages.yml`, que compila a landing page e a publica no GitHub Pages. Sem mudanças, o site fica como está: a lista de versões se atualiza sozinha no navegador.

A versão aumenta sozinha a partir da última tag: `v0.1.0`, `v0.1.1`, `v0.1.2`… Para uma mudança maior, informe a versão: `release.ps1 0.2.0`. Com `-Draft`, o release fica como rascunho e a landing page não é publicada.

O script não roda o teste com dois jogos: rode `scripts/e2e.sh` antes para cada versão.

### Landing page

O site fica em `landing-page/` (Next.js estático, precisa do Node.js e do pnpm).

```powershell
pnpm --dir landing-page install
```

```powershell
pnpm --dir landing-page dev
```

Antes da primeira publicação, escolha **GitHub Actions** em **Settings > Pages > Source** no GitHub. Para publicar só a página, sem um release:

```powershell
gh workflow run pages.yml
```

# Self-Host Worlds

Mod Fabric para **Minecraft 26.4.1** que adiciona o botão **Self-Host Worlds** ao menu inicial.

O mundo fica guardado no Google Drive. Ao clicar em **Jogar**:

- se alguém já está com o mundo aberto, você entra no jogo dessa pessoa pelo Radmin VPN;
- se ninguém está jogando, o mod baixa a versão mais nova, abre o mundo e libera para os amigos;
- se alguém está abrindo ou salvando, você espera e entra (ou hospeda) assim que der.

Quando quem hospeda sai, o mundo é enviado ao Drive e os outros são desconectados. Basta outra pessoa clicar em **Jogar** para continuar.

## Instalar (todo mundo)

1. Minecraft 26.4.1 com Fabric Loader 0.20.1 ou mais novo.
2. Na pasta `mods`: [Fabric API](https://modrinth.com/mod/fabric-api) e `selfhost-worlds-0.1.0.jar`.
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

## Como fica no Drive

```
Self-Host Worlds/
└── 9f2c.../              um mundo; o nome é um hash e só esta pasta é compartilhada
    ├── manifest.json     nome do mundo, versão atual, quem salvou e lista de backups
    ├── mundo-00012.zip   versão atual
    └── backup/           pelo menos as 3 versões anteriores
```

O `manifest.json` serve para consulta: editar não muda o que o mod abre. Mundos criados antes dessa organização são movidos sozinhos na próxima vez que o dono salvar.
Para descobrir qual pasta é de qual mundo, abra o `manifest.json` dela.

## Se algo der errado

- **Queda de luz, internet ou jogo:** o progresso continua no PC de quem hospedava. O mod tenta enviar de novo 3 vezes; se não der, ao abrir o mod use **Enviar progresso** ou **Jogar**. Enquanto isso, os amigos veem um aviso antes de abrir uma versão antiga.
- **Duas pessoas com progresso diferente:** nada é sobrescrito. Vale a versão que já está no Drive, e a outra vai para o Um jogador com o nome `<mundo> (não enviado)`.
- **Voltar no tempo:** ao fechar o mundo, quem hospedou ganha um backup em `backups/selfhost/<mundo>`, dentro da pasta do jogo. Ficam os 5 mais novos. O Drive também guarda versões anteriores em `backup/`. Para voltar a uma delas pelo Drive, com ninguém jogando, apague o zip atual e mova o do backup para o lugar dele.
- **Abrir um backup:** crie uma pasta nova dentro de `saves` e extraia o zip nela. O mundo aparece no Um jogador.

## Segurança

- O servidor abre **sem verificação de conta**: qualquer pessoa na mesma rede do Radmin ou na sua rede local pode entrar com o nome de outra. Use uma rede do Radmin com senha, só com amigos.
- O login do Google dá ao mod acesso ao Drive inteiro da pessoa e fica em `%USERPROFILE%\.selfhost-worlds\config.json`. **Nunca envie esse arquivo a ninguém.**
- O código de convite contém a credencial do app, mas não dá acesso a nenhum Drive sozinho.

## Jogadores e skins

Cada pessoa é identificada pelo **nome** no jogo, seja host ou convidado. Se alguém trocar de nome, ou mudar maiúsculas e minúsculas, vira um jogador novo.
A skin de quem tem conta original aparece para todos. Contas não originais ficam com a skin padrão.

## Desenvolver

Precisa do Java 25.

```powershell
.\gradlew build          # gera build/libs/selfhost-worlds-0.1.0.jar e roda os testes
```

`scripts/e2e.sh` (Git Bash e Node.js) abre dois Minecrafts de verdade contra um Drive falso e testa o ciclo completo.

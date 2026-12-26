import { Demo } from "@/components/Demo";
import { Releases } from "@/components/Releases";
import { fetchReleases, REPO_URL } from "@/lib/releases";

export default async function Page() {
  // GitHub being down must not break the build: the browser asks again anyway.
  const releases = await fetchReleases(process.env.GITHUB_TOKEN).catch((error) => {
    console.warn("Releases não carregadas no build:", error);
    return [];
  });

  return (
    <>
      <header className="sky">
        <nav className="wrap" aria-label="Seções">
          <a href="#como-funciona">Como funciona</a>
          <a href="#baixar">Baixar</a>
          <a href="#instalar">Instalar</a>
          <a href="#ajuda">Ajuda</a>
        </nav>
        <div className="wrap hero">
          <div className="menu">
            <div className="logo">
              <h1>Self-Host Worlds</h1>
              <p className="splash">Sem servidor pago!</p>
            </div>
            <p className="lead">
              Um mod de Minecraft para o grupo dividir o mesmo mundo. Ele fica no Google Drive, e qualquer amigo pode abrir, mesmo quando o
              dono não está.
            </p>
            <a className="mc-button" href="#baixar">
              Baixar o mod
            </a>
            <a className="mc-button" href="#instalar">
              Como instalar
            </a>
          </div>
          <Demo />
        </div>
      </header>

      <main>
        <section className="ground dirt" id="como-funciona">
          <div className="wrap">
            <h2>O que acontece quando você clica em Jogar</h2>
            <p className="intro">
              Normalmente o mundo fica no PC de uma pessoa, e o grupo só joga quando ela está online. Com o mod, o botão Jogar resolve quem
              hospeda.
            </p>
            <div className="cases">
              <div className="panel">
                <h3>Ninguém está jogando</h3>
                <p>O mod baixa a versão mais nova do Drive, abre o mundo no seu PC e libera a entrada dos amigos.</p>
              </div>
              <div className="panel">
                <h3>Um amigo já está jogando</h3>
                <p>Você entra direto no jogo dele pelo Radmin VPN, sem digitar IP.</p>
              </div>
              <div className="panel">
                <h3>Alguém está abrindo ou salvando</h3>
                <p>Você espera na tela do mod e entra, ou hospeda, assim que der.</p>
              </div>
            </div>
            <p className="after">
              Quando quem hospeda sai, o mundo é enviado ao Drive e os outros são desconectados. Para continuar, basta outra pessoa clicar em
              Jogar.
            </p>
          </div>
        </section>

        <section className="ground stone" id="baixar">
          <div className="wrap">
            <h2>Baixar</h2>
            <p className="intro">Escolha o arquivo da sua versão do Minecraft. O grupo inteiro precisa usar a mesma versão do jogo.</p>
            <Releases initial={releases} />
          </div>
        </section>

        <section className="ground stone" id="instalar">
          <div className="wrap">
            <h2>Instalar</h2>
            <p className="intro">Todo mundo do grupo faz esta parte.</p>
            <ol className="panel steps">
              <li>
                <h3>Instale o Fabric</h3>
                <p>
                  Use o <a href="https://fabricmc.net/use/installer/">instalador do Fabric</a> na sua versão do Minecraft, com o Fabric Loader
                  0.20.1 ou mais novo.
                </p>
              </li>
              <li>
                <h3>Coloque dois arquivos na pasta mods</h3>
                <p>
                  A <a href="https://modrinth.com/mod/fabric-api">Fabric API</a> da sua versão e o <a href="#baixar">jar do Self-Host Worlds</a>.
                </p>
              </li>
              <li>
                <h3>Entrem na mesma rede do Radmin VPN</h3>
                <p>
                  Instale o <a href="https://www.radmin-vpn.com/">Radmin VPN</a> e deixe ligado. Crie uma rede com senha, só para os amigos.
                </p>
              </li>
              <li>
                <h3>Libere o Java no firewall</h3>
                <p>Se o Firewall do Windows perguntar, permita em redes privadas e públicas.</p>
              </li>
            </ol>

            <h2 className="second">Entrar no mundo</h2>
            <p className="intro">Abra o jogo e clique em Self-Host Worlds no menu inicial.</p>
            <div className="paths">
              <div className="panel">
                <h3>Recebi um convite</h3>
                <ol>
                  <li>Clique em Usar convite.</li>
                  <li>Cole o código que seu amigo mandou.</li>
                  <li>Entre com a conta Google que ele liberou.</li>
                  <li>Clique em Jogar.</li>
                </ol>
                <p>Você não precisa criar nada no Google Cloud.</p>
              </div>
              <div className="panel">
                <h3>Vou compartilhar meu mundo</h3>
                <ol>
                  <li>Crie a credencial do Google, uma única vez (passo a passo abaixo).</li>
                  <li>Clique em Compartilhar mundo e escolha um mundo do Um jogador. O original não é alterado.</li>
                  <li>Clique em Convidar e mande ao amigo o código, que já foi copiado.</li>
                  <li>Digite o e-mail Google dele e clique em Liberar acesso.</li>
                </ol>
              </div>
            </div>
            <details className="fold">
              <summary className="mc-button">Criar a credencial do Google</summary>
              <div className="panel">
                <ol>
                  <li>
                    Abra o <a href="https://console.cloud.google.com">Google Cloud Console</a> e crie um projeto.
                  </li>
                  <li>
                    Em <b>APIs e serviços &gt; Biblioteca</b>, ative a <b>Google Drive API</b>.
                  </li>
                  <li>
                    Em <b>Google Auth Platform</b>, preencha o nome do app e o e-mail, com público <b>Externo</b>.
                  </li>
                  <li>
                    Em <b>Público-alvo</b>, clique em <b>Publicar app</b>. Se ficar em “Teste”, o login de todos expira a cada 7 dias.
                  </li>
                  <li>
                    Em <b>Clientes</b>, crie um cliente do tipo <b>App para computador</b> e copie o ID do cliente e a chave secreta.
                  </li>
                  <li>
                    No jogo, abra <b>Self-Host Worlds &gt; Compartilhar mundo</b>, cole os dois valores e entre com sua conta.
                  </li>
                </ol>
                <p>
                  O Google vai avisar que o app não foi verificado. É esperado, porque a credencial é sua: clique em{" "}
                  <b>Avançado &gt; Acessar</b> e marque a caixa de acesso ao Drive.
                </p>
              </div>
            </details>
          </div>
        </section>

        <section className="ground slate" id="ajuda">
          <div className="wrap">
            <h2>Se algo der errado</h2>
            <div className="questions">
              <details className="fold">
                <summary className="mc-button">A luz, a internet ou o jogo caiu</summary>
                <p className="panel">
                  O progresso continua no PC de quem hospedava. Essa pessoa abre o mod e clica em Enviar progresso ou em Jogar. Enquanto isso,
                  os amigos veem um aviso antes de abrir uma versão antiga.
                </p>
              </details>
              <details className="fold">
                <summary className="mc-button">Duas pessoas ficaram com progresso diferente</summary>
                <p className="panel">
                  Nada é sobrescrito. Vale a versão que já está no Drive, e a outra vai para o Um jogador com “(não enviado)” no nome.
                </p>
              </details>
              <details className="fold">
                <summary className="mc-button">Quero voltar para um backup</summary>
                <p className="panel">
                  Quem hospedou tem os 5 backups mais novos em backups/selfhost, dentro da pasta do jogo. Crie uma pasta nova em saves e extraia
                  o zip nela: o mundo aparece no Um jogador. O Drive também guarda pelo menos as 3 versões anteriores.
                </p>
              </details>
              <details className="fold">
                <summary className="mc-button">O grupo vai mudar de versão do Minecraft</summary>
                <p className="panel">
                  Abrir o mundo em uma versão mais nova o converte, e quem ficou na antiga não entra mais. O mod avisa antes. Atualizem todos
                  juntos.
                </p>
              </details>
            </div>

            <div className="tooltip">
              <h3>Antes de jogar, saiba disto</h3>
              <ul>
                <li>
                  O servidor abre sem verificar a conta. Quem estiver na mesma rede do Radmin, ou na sua rede local, pode entrar com o nome de
                  outra pessoa. Use uma rede com senha, só com amigos.
                </li>
                <li>O login do Google dá ao mod acesso ao seu Drive inteiro.</li>
                <li>
                  Esse login fica no seu PC, em <code>%USERPROFILE%\.selfhost-worlds\config.json</code>. Nunca envie esse arquivo a ninguém.
                </li>
              </ul>
            </div>
          </div>
        </section>
      </main>

      <footer className="ground bedrock">
        <div className="wrap">
          <p>
            <a href={REPO_URL}>Código no GitHub</a>
            <a href={`${REPO_URL}/issues`}>Relatar um problema</a>
          </p>
          <p>Não é um produto oficial do Minecraft. Não é aprovado nem associado à Mojang ou à Microsoft.</p>
        </div>
      </footer>
    </>
  );
}

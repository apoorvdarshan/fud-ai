export default {
  updated: "2026-12-30",
  title: "Contador de calorias com IA grátis: iPhone, Android, Mac e PC",
  description: "O Fud AI é um contador de calorias com IA, grátis e de código aberto, para iPhone, Android, Mac e Windows. Registre por foto, código de barras, voz ou texto.",
  heading: "Contador de calorias com IA grátis",
  lead: "O **Fud AI** é um contador de calorias com IA grátis para iPhone, iPad, Android, Mac e Windows. Registre suas refeições por foto, código de barras, voz, texto ou entrada manual e revise cada estimativa antes de salvar. O app é de código aberto (licença MIT), não tem anúncios e não exige conta no Fud AI.",
  facts: "Grátis com sua própria chave · Código aberto · Atualizado em 30 de dezembro de 2026",
  skip: "Pular para o conteúdo",
  appStoreLabel: "Baixar na",
  playLabel: "Disponível no",
  imageAlt: "Fud AI: “Just say what you ate.” Brulee, uma personagem cor-de-rosa em forma de sorvete, diz que ovo na torrada e um latte somam 454 calorias, com fotos recortadas de lámen, torrada, latte e maçã.",
  receipt: {
    label: "O que o Fud AI cobra pelo app principal",
    rows: [
      ["Registro manual", "R$ 0"],
      ["Código de barras", "R$ 0"],
      ["Sua própria chave de IA", "R$ 0*"],
      ["Coach, treinos, widgets", "R$ 0"],
      ["Anúncios", "nenhum"],
    ],
    total: ["Você nos deve", "R$ 0"],
    foot: "*O provedor de IA pode cobrar, mas vários têm nível gratuito.",
  },
  sections: [
    { title: "Existe contador de calorias com IA grátis? Sim.", blocks: [
      "Com a opção **Traga sua própria chave**, você escolhe um provedor de IA e usa a sua chave de API no app. O Fud AI não cobra por isso nem limita o uso da chave. Já o provedor pode cobrar, então confira antes os limites e os preços dele.",
      { list: [
        "**Google Gemini:** tem um nível gratuito para modelos, contas e regiões elegíveis, e criar a chave não exige cartão de crédito. Veja [como criar uma chave de API do Gemini](/guides/gemini-api-key) (guia em inglês).",
        "**OpenRouter:** oferece modelos gratuitos, com limites de uso.",
        "**No seu computador:** rode um modelo de IA com o Ollama.",
        "**No celular:** em aparelhos compatíveis, use um modelo que roda no próprio aparelho.",
        "**Sem chave de IA:** o código de barras, a entrada manual e as refeições salvas funcionam sem chave.",
      ] },
    ] },
    { title: "3 scans de IA grátis, sem configurar nada", sun: true, blocks: [
      "Se você não tem um plano, o app oferece 3 scans de IA grátis, uma única vez, para fotos e textos, enquanto durar a cota gratuita do dia, que é compartilhada entre os usuários. Depois, use a sua própria chave, sem pagar nada ao Fud AI, ou assine o **Plus**, um plano pago e opcional em que o Fud AI cuida da IA para você. O Plus não tem teste grátis. Os scans grátis e o Plus existem só no iPhone, iPad e Android.",
    ] },
    { title: "Como registrar uma refeição", shot: { file: "food", alt: "Registro de uma tigela de iogurte com foto, calorias, macros e porção" }, blocks: [
      { list: [
        "**Foto:** tire ou escolha fotos da refeição e adicione uma nota, como “sem óleo” ou “porção grande”. Com a sua própria chave ou com o Plus, cada análise aceita até 10 fotos (alguns modelos aceitam menos). Nos scans grátis, são até 3.",
        "**Código de barras:** escaneie alimentos embalados para buscar as informações nutricionais no Open Food Facts, um banco de dados público de produtos.",
        "**Voz ou texto:** descreva o que você comeu, falando ou digitando, por exemplo “arroz, feijão, bife acebolado e salada”.",
        "**Entrada manual:** se você já sabe as calorias e os macros, é só digitar. Também dá para repetir uma refeição salva.",
      ] },
      "Toda estimativa abre primeiro na tela **Revisar alimento**. Ali você pode corrigir o nome, os gramas, as calorias e os nutrientes. A foto não mostra quanto óleo foi na panela, então vale dar uma olhada.",
    ] },
    { title: "Como usar a sua própria chave", blocks: [
      [
        "Instale o Fud AI pela App Store ou pelo Google Play.",
        "Crie uma chave no provedor que você escolheu, por exemplo [uma chave grátis do Google Gemini](/guides/gemini-api-key) (em inglês).",
        "Em **Ajustes → Acesso à IA**, mude o **Modo de IA** para **BYOK** (sua própria chave).",
        "Em **Ajustes → Modelos de IA**, escolha o provedor e o modelo e cole a sua chave de API.",
        "Registre uma refeição de teste e confira o resultado em **Revisar alimento**.",
      ],
    ] },
    { title: "Mais do que um contador de calorias", shot: { file: "progress", alt: "Tela de progresso com gráfico de peso, linha da meta e previsão" }, blocks: [
      "O Fud AI é um app grátis para contar calorias, mas no celular ele também tem:",
      { list: [
        "Proteína, carboidratos, gordura e mais de 30 outros nutrientes, quando os dados estão disponíveis",
        "Metas pessoais de calorias e macros, calculadas com fórmulas publicadas",
        "Peso, gordura corporal, água e um cronômetro de jejum opcional",
        "Um diário de treinos com 877 exercícios",
        "O Coach, um chat com IA que responde com base no seu diário (precisa de uma IA, por exemplo com a sua própria chave)",
        "Widgets, app para Apple Watch e sincronização opcional com o Apple Health ou o Health Connect",
      ] },
    ] },
    { title: "Seu diário fica no seu aparelho", blocks: [
      "O Fud AI não tem login, e nós não guardamos uma cópia do seu diário na nuvem, a menos que você conecte o ChatGPT nas configurações. Nesse caso, nosso servidor guarda uma cópia criptografada das suas refeições, da água e das metas dos últimos 90 dias. O app não rastreia você para fins de publicidade nem acompanha o seu comportamento.",
      "Com a sua própria chave, o que você envia para a IA vai do celular direto para o provedor que você escolheu. As chaves ficam no Keychain do iOS ou em um armazenamento protegido pelo Android Keystore. Saiba mais na [Política de Privacidade](/privacy) (em inglês).",
    ] },
    { title: "Fud AI no computador", blocks: [
      "O Fud AI também tem um [app grátis para Mac e Windows](/download) (página em inglês). Ele usa a sua própria IA e funciona sozinho ou junto com o diário do celular. Por enquanto, está só em inglês.",
      "Usa Linux ou prefere o terminal? Instale com `npm install -g fud-ai` ou `brew install fud-ai`. Depois, `fud-ai web` abre o Fud AI no navegador e `fud-ai tui`, no próprio terminal.",
    ] },
    { title: "Em português e de código aberto", blocks: [
      "O app para iPhone, iPad e Android está disponível em 20 idiomas, incluindo o português do Brasil. O código-fonte está no [GitHub](https://github.com/apoorvdarshan/fud-ai), aberto para quem quiser conferir.",
    ] },
  ],
  faqTitle: "Perguntas frequentes",
  faqs: [
    ["O Fud AI é grátis?", "Sim. Instalar o app é grátis, e ele não tem anúncios. O Fud AI também não cobra nada para você usar a sua própria chave de API, mas o provedor de IA pode cobrar pelo uso."],
    ["Preciso de uma chave de API?", "Não para tudo. O código de barras, a entrada manual e as refeições salvas funcionam sem chave. Para estimativas com IA, use a sua própria chave ou experimente os 3 scans grátis."],
    ["Contar calorias por foto é confiável?", "O resultado é uma estimativa, não uma medição. Óleo, molhos e o tamanho da porção são difíceis de ver em uma foto. Adicione uma nota, pese a comida quando isso fizer diferença e corrija os números em Revisar alimento antes de salvar."],
    ["O plano Plus tem teste grátis?", "Não. Para experimentar antes de assinar, use os 3 scans de IA grátis, oferecidos uma única vez a quem não tem um plano, enquanto durar a cota gratuita do dia. O Plus é opcional."],
    ["O app está em português?", "Sim, no iPhone, no iPad e no Android. A versão para computador, por enquanto, está só em inglês."],
    ["Onde coloco a minha chave de API?", "Em Ajustes → Acesso à IA, mude o Modo de IA para BYOK (sua própria chave). Depois, em Ajustes → Modelos de IA, escolha o provedor e o modelo e cole a chave."],
    ["Em quais celulares o Fud AI funciona?", "No iPhone e no iPad com iOS ou iPadOS 17.6 ou posterior e em celulares com Android 8.0 ou posterior."],
  ],
  more: {
    title: "Continue lendo",
    note: "Páginas em inglês.",
    links: [
      "[Esta página em inglês](/free-ai-calorie-tracker), com mais detalhes sobre o que é grátis",
      "[Como criar uma chave grátis da API do Gemini](/guides/gemini-api-key)",
      "[Fud AI para Mac e Windows](/download)",
      "[Scanner de alimentos com IA](/ai-food-scanner): registro por foto, voz e código de barras",
      "[Contador de calorias de código aberto](/open-source-calorie-tracker)",
      "[Política de Privacidade](/privacy) · [Termos de Serviço](/terms)",
    ],
  },
  get: {
    title: "Comece pela sua próxima refeição.",
    text: "Para iPhone e iPad com iOS 17.6 ou posterior e Android 8.0 ou posterior. Também para [Mac e Windows](/download).",
    star: "Dê uma estrela ao Fud AI no GitHub",
  },
};

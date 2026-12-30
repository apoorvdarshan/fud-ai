export default {
  updated: "2026-12-30",
  title: "Contacalorie con IA gratis: foto, voce e codice a barre",
  description: "Contacalorie con IA gratis e open source per iPhone, Android, Mac e Windows. Registra i pasti con foto, voce, testo o codice a barre. Senza pubblicità né account.",
  heading: "Contacalorie con IA gratis",
  lead: "**Fud AI** è un contacalorie con IA gratis per iPhone, iPad, Android, Mac e Windows. Fotografa il piatto, inquadra un codice a barre, detta o scrivi cosa hai mangiato, poi controlla i numeri prima di salvare. L’app è open source, non ha pubblicità e non richiede un account Fud AI.",
  facts: "Gratis con la tua chiave · Open source · Aggiornato il 30 dicembre 2026",
  skip: "Vai al contenuto",
  appStoreLabel: "Scarica su",
  playLabel: "Disponibile su",
  imageAlt: "Fud AI: “Just say what you ate” (“Di’ semplicemente cosa hai mangiato”). Brulee, un personaggio a forma di gelato rosa, dice che un toast con l’uovo e un latte macchiato fanno 454 calorie. Sotto, foto ritagliate di ramen, toast, latte macchiato e una mela.",
  receipt: {
    label: "Il conto di Fud AI per l’app principale",
    rows: [
      ["Inserimento manuale", "0\u00a0€"],
      ["Codici a barre", "0\u00a0€"],
      ["IA con la tua chiave", "0\u00a0€*"],
      ["Coach, allenamenti, widget", "0\u00a0€"],
      ["Pubblicità", "nessuna"],
    ],
    total: ["Ci devi", "0\u00a0€"],
    foot: "*Il fornitore di IA può farti pagare, ma diversi hanno un piano gratuito.",
  },
  sections: [
    { title: "Esiste un contacalorie con IA gratis? Sì.", blocks: [
      "Con **Porta la tua chiave** scegli un fornitore di IA e incolli la sua chiave API in Fud AI. Fud AI non ti fa pagare nulla per questo e non mette limiti di utilizzo. Il fornitore, invece, ha i suoi limiti e può farti pagare: controlla le sue condizioni prima di iniziare.",
      { list: [
        "**Google Gemini** ha un piano gratuito per alcuni modelli, account e aree geografiche, e per creare una chiave non serve la carta di credito. Ecco [come ottenere una chiave API gratuita di Gemini](/guides/gemini-api-key) (guida in inglese).",
        "**OpenRouter** offre modelli gratuiti, con un limite al numero di richieste.",
        "**Il tuo computer:** puoi far girare un modello con Ollama.",
        "**Il telefono stesso:** se è compatibile, puoi usare un modello che funziona direttamente sul dispositivo.",
        "**Senza IA:** codici a barre, inserimento manuale e pasti salvati non hanno bisogno di nessuna chiave.",
      ] },
    ] },
    { title: "3 scansioni IA gratuite, senza configurare nulla", sun: true, blocks: [
      "Vuoi prima fare una prova? Senza abbonamento, nelle app per iPhone, iPad e Android hai 3 scansioni IA gratuite per foto e testo. Le ricevi una volta sola e puoi usarle finché non si esaurisce la quota gratuita del giorno, condivisa tra tutti gli utenti.",
      "Poi continui gratis in Fud AI con la tua chiave, oppure scegli **Plus**, l’abbonamento facoltativo a pagamento con cui all’IA pensa Fud AI. Plus non ha una prova gratuita.",
    ] },
    { title: "Come registrare un pasto", shot: { file: "food", alt: "Una ciotola di yogurt registrata nell’app, con foto, calorie, macro e porzione" }, blocks: [
      { list: [
        "**Foto:** scatta o scegli le foto del pasto e aggiungi una nota, per esempio “mezza porzione” o “condito con due cucchiai d’olio”. Con la tua chiave puoi inviare fino a 10 foto alla volta (alcuni modelli ne accettano meno), con le scansioni gratuite fino a 3 foto.",
        "**Codice a barre:** inquadra quello sulla confezione e l’app cerca i valori su Open Food Facts, un database pubblico di prodotti. Non serve nessuna chiave.",
        "**Voce o testo:** detta o scrivi “80 grammi di pasta al pomodoro con un po’ di parmigiano e un’insalata mista”.",
        "**Inserimento manuale:** scrivi le calorie e i macro che conosci già, oppure riutilizza un pasto salvato.",
      ] },
      "Ogni stima dell’IA si apre prima in **Rivedi alimento**, dove puoi correggere nome, grammi, calorie e nutrienti. Una foto non dice quanto olio c’è in padella, quindi conviene dare un’occhiata ai numeri.",
    ] },
    { title: "Come configurare la tua chiave API", blocks: [
      [
        "Installa Fud AI dall’App Store o da Google Play.",
        "Crea una chiave sul sito del fornitore che preferisci, per esempio [quella gratuita di Google Gemini](/guides/gemini-api-key) (guida in inglese).",
        "In **Impostazioni → Accesso IA** imposta **Modalità IA** su **BYOK** (la tua chiave).",
        "In **Impostazioni → Modelli IA** seleziona il fornitore e il modello, poi incolla la chiave.",
        "Registra un pasto di prova e controllalo in **Rivedi alimento**.",
      ],
    ] },
    { title: "Non solo calorie", shot: { file: "progress", alt: "La schermata Progressi con il grafico del peso, la linea dell’obiettivo e la previsione" }, blocks: [
      "Oltre a contare le calorie, nell’app gratuita per il telefono trovi:",
      { list: [
        "Proteine, carboidrati, grassi e più di 30 altri nutrienti, quando i dati sono disponibili",
        "Obiettivi personali di calorie e macro, calcolati con formule pubblicate",
        "Peso, grasso corporeo, acqua e, se vuoi, un timer per il digiuno",
        "Un diario degli allenamenti con 877 esercizi",
        "Coach, una chat con l’IA che risponde in base al tuo diario (serve un’IA configurata, per esempio con la tua chiave)",
        "Widget, app per Apple Watch e sincronizzazione facoltativa con Apple Health o Health Connect",
      ] },
    ] },
    { title: "Il diario resta sul tuo dispositivo", blocks: [
      "Non devi accedere con un account e Fud AI non conserva copie del tuo diario sui propri server, a meno che tu non colleghi ChatGPT nelle impostazioni. In quel caso il nostro server conserva una copia cifrata di pasti, acqua e obiettivi degli ultimi 90 giorni. L’app non ti traccia, né per la pubblicità né per studiare il tuo comportamento. Con la tua chiave, le richieste vanno dal telefono direttamente al fornitore che hai scelto. Le chiavi sono custodite nel Portachiavi di iOS o in uno spazio protetto dall’Android Keystore.",
      "Il codice è pubblico su [GitHub](https://github.com/apoorvdarshan/fud-ai) con licenza MIT, quindi chiunque può controllarlo. Trovi i dettagli nell’[informativa sulla privacy](/privacy) (in inglese).",
    ] },
    { title: "Anche sul computer", blocks: [
      "C’è anche un’[app gratuita per Mac e Windows](/download) (pagina in inglese). Usa la tua IA e funziona da sola oppure con il diario che hai sul telefono. Per ora è solo in inglese.",
      "Su Linux, o se preferisci il terminale, installala con `npm install -g fud-ai`. Poi `fud-ai web` la apre nel browser e `fud-ai tui` nel terminale.",
    ] },
  ],
  faqTitle: "Domande frequenti",
  faqs: [
    ["Fud AI è un’app conta calorie gratis?", "Sì. Si installa gratis, non ha pubblicità e non richiede un account. Anche usare la tua chiave API in Fud AI non costa nulla; il fornitore di IA, però, può far pagare l’utilizzo."],
    ["Mi serve una chiave API?", "Non per tutto. Codici a barre, inserimento manuale e pasti salvati funzionano senza. Per le stime dell’IA usa la tua chiave o prova le 3 scansioni gratuite."],
    ["Quanto sono precise le calorie calcolate da una foto?", "Sono stime, non misurazioni. Olio, salse e quantità si valutano male da una foto. Aggiungi una nota, pesa gli alimenti quando serve e correggi i numeri in Rivedi alimento prima di salvare."],
    ["Plus ha una prova gratuita?", "No. Senza abbonamento hai 3 scansioni IA gratuite, una volta sola, finché dura la quota condivisa del giorno. Plus è facoltativo, e con la tua chiave Fud AI resta gratis."],
    ["L’app è in italiano?", "Sì. Le app per iPhone, iPad e Android sono disponibili in 20 lingue, italiano compreso. La versione per computer per ora è solo in inglese."],
    ["Su quali telefoni funziona?", "Su iPhone e iPad con iOS o iPadOS 17.6 o versioni successive, e sui telefoni con Android 8.0 o versioni successive."],
  ],
  more: {
    title: "Per saperne di più",
    note: "Queste pagine sono in inglese.",
    links: [
      "[Questa pagina in inglese](/free-ai-calorie-tracker), con più dettagli su cosa è gratis",
      "[Come ottenere una chiave API gratuita di Gemini](/guides/gemini-api-key)",
      "[Fud AI per Mac e Windows](/download)",
      "[Scanner di alimenti con IA](/ai-food-scanner): foto, voce e codice a barre",
      "[Contacalorie open source](/open-source-calorie-tracker)",
      "[Informativa sulla privacy](/privacy) · [Termini di servizio](/terms)",
    ],
  },
  get: {
    title: "Comincia dal prossimo pasto.",
    text: "Per iPhone e iPad con iOS o iPadOS 17.6 o successivo, e per Android 8.0 o successivo. Anche per [Mac e Windows](/download).",
    star: "Metti una stella a Fud AI su GitHub",
  },
};

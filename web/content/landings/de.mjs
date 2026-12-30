export default {
  updated: "2026-12-30",
  title: "Kostenloser KI-Kalorienzähler: Foto, Sprache, Barcode",
  description: "Kalorien zählen per Foto, Sprache, Text oder Barcode: Fud AI ist ein kostenloser KI-Kalorienzähler für iPhone, Android, Mac und Windows. Ohne Werbung, ohne Konto.",
  heading: "Kostenloser KI-Kalorienzähler",
  lead: "**Fud AI** ist ein kostenloser KI-Kalorienzähler für iPhone, iPad, Android, Mac und Windows. Fotografiere deine Mahlzeit, scanne einen Barcode oder sag einfach, was du gegessen hast. Tippen geht auch. Bevor du speicherst, prüfst du die Werte. Die App ist Open Source und werbefrei, und du brauchst kein Konto bei Fud AI.",
  facts: "Kostenlos mit eigenem Schlüssel · Open Source · Stand: 30. Dezember 2026",
  skip: "Zum Inhalt springen",
  appStoreLabel: "Laden im",
  playLabel: "Jetzt bei",
  imageAlt: "Fud AI mit dem englischen Satz „Just say what you ate.“ (Sag einfach, was du gegessen hast). Brulee, eine rosa Eisfigur, sagt, dass Ei auf Toast und ein Latte zusammen 454 Kalorien haben. Darunter ausgeschnittene Fotos von Ramen, Toast, einem Latte und einem Apfel.",
  receipt: {
    label: "Was die App ohne Plus kostet",
    rows: [
      ["Von Hand eintragen", "0\u00a0€"],
      ["Barcodes scannen", "0\u00a0€"],
      ["Eigener KI-Schlüssel", "0\u00a0€*"],
      ["Coach, Training, Widgets", "0\u00a0€"],
      ["Werbung", "keine"],
    ],
    total: ["Du zahlst uns", "0\u00a0€"],
    foot: "*Dein KI-Anbieter kann Geld verlangen, mehrere haben aber ein kostenloses Kontingent.",
  },
  sections: [
    { title: "Gibt es einen kostenlosen KI-Kalorienzähler? Ja.", blocks: [
      "Mit der Option **Eigenen Schlüssel mitbringen** suchst du dir einen KI-Anbieter aus und fügst dessen API-Schlüssel in Fud AI ein. Fud AI berechnet dafür nichts und begrenzt auch nicht, wie oft du ihn nutzt. Der Anbieter hat aber eigene Limits und kann Geld verlangen. Schau dir das am besten vorher an.",
      { list: [
        "**Google Gemini** hat ein kostenloses Kontingent für bestimmte Modelle, Konten und Regionen. Um einen Schlüssel zu erstellen, brauchst du keine Kreditkarte. Wie das geht, steht in der [Anleitung zum kostenlosen Gemini-API-Schlüssel](/guides/gemini-api-key) (auf Englisch).",
        "**OpenRouter** bietet kostenlose Modelle, bei denen die Zahl der Anfragen begrenzt ist.",
        "**Dein eigener Computer:** Mit Ollama läuft das KI-Modell auf deinem Rechner.",
        "**Dein Handy:** Auf unterstützten Handys läuft ein Modell direkt auf dem Gerät.",
        "**Ganz ohne KI:** Barcodes, manuelle Eingabe und gespeicherte Mahlzeiten funktionieren ohne Schlüssel.",
      ] },
    ] },
    { title: "3 kostenlose KI-Scans, ganz ohne Einrichtung", sun: true, blocks: [
      "Du willst erst mal ausprobieren, ob dir das liegt? Ohne Abo bekommst du in den Apps für iPhone, iPad und Android einmalig 3 kostenlose KI-Scans für Fotos und Text, solange das gemeinsame Tageskontingent aller Nutzer reicht.",
      "Danach nutzt du kostenlos deinen eigenen Schlüssel oder nimmst **Plus**. Das ist ein optionales, kostenpflichtiges Abo, bei dem sich Fud AI um die KI kümmert. Einen kostenlosen Probezeitraum hat Plus nicht.",
    ] },
    { title: "Kalorien zählen per Foto, Barcode oder Sprache", shot: { file: "food", alt: "Eintrag für eine Joghurt-Bowl mit Foto, Kalorien, Makros und Portion" }, blocks: [
      { list: [
        "**Foto:** Fotografiere dein Essen oder wähle vorhandene Fotos aus. Dazu kannst du eine Notiz schreiben, etwa „halbe Portion“ oder „in Butter gebraten“. Mit eigenem Schlüssel gehen bis zu 10 Fotos auf einmal (bei manchen Modellen weniger), bei den kostenlosen Scans bis zu 3 Fotos pro Scan.",
        "**Barcode:** Scanne verpackte Lebensmittel. Die Nährwerte kommen aus Open Food Facts, einer öffentlichen Produktdatenbank. Dafür brauchst du keinen Schlüssel.",
        "**Sprache oder Text:** Sag oder tippe zum Beispiel „ein Teller Linsensuppe und zwei Scheiben Roggenbrot mit Butter“.",
        "**Manuelle Eingabe:** Trag Kalorien und Makros ein, die du schon kennst, oder nimm eine gespeicherte Mahlzeit.",
      ] },
      "Jede Schätzung der KI öffnet sich zuerst unter **Essen prüfen**. Dort kannst du Namen, Grammzahl, Kalorien und Nährwerte ändern. Wie viel Öl in der Pfanne war, verrät kein Foto. Ein kurzer Blick lohnt sich also.",
    ] },
    { title: "So richtest du deinen eigenen KI-Schlüssel ein", blocks: [
      [
        "Installiere Fud AI aus dem App Store oder über Google Play.",
        "Erstelle bei deinem Anbieter einen Schlüssel, zum Beispiel [einen kostenlosen bei Google Gemini](/guides/gemini-api-key) (Anleitung auf Englisch).",
        "Stell unter **Einstellungen → KI-Zugang** den **KI-Modus** auf **BYOK** (eigener Schlüssel).",
        "Wähle unter **Einstellungen → KI-Modelle** den Anbieter und das Modell aus und füge den Schlüssel ein.",
        "Trag zum Testen eine Mahlzeit ein und sieh sie dir unter **Essen prüfen** an.",
      ],
    ] },
    { title: "Mehr als Kalorien zählen", shot: { file: "progress", alt: "Fortschritt mit Gewichtskurve, Ziellinie und Prognose" }, blocks: [
      "Das alles steckt in der kostenlosen App fürs Handy:",
      { list: [
        "Protein, Kohlenhydrate, Fett und mehr als 30 weitere Nährstoffe, sofern Daten dazu vorliegen",
        "Persönliche Kalorien- und Makroziele, berechnet mit veröffentlichten Formeln",
        "Gewicht, Körperfett, Wasser und auf Wunsch ein Fasten-Timer",
        "Ein Trainingstagebuch mit 877 Übungen",
        "Coach, ein KI-Chat, der anhand deiner eigenen Einträge antwortet (dafür brauchst du eine KI, etwa über deinen eigenen Schlüssel)",
        "Widgets, eine App für die Apple Watch und auf Wunsch der Abgleich mit Apple Health oder Health Connect",
      ] },
    ] },
    { title: "Dein Tagebuch bleibt auf deinem Gerät", blocks: [
      "Fud AI hat keinen Login und speichert keine Kopie deines Tagebuchs in einer eigenen Cloud, außer du verbindest in den Einstellungen ChatGPT. Dann liegt eine verschlüsselte Kopie von Essen, Wasser und Zielen der letzten 90 Tage auf unserem Server. Auch Werbe- oder Verhaltens-Tracking gibt es in der App nicht. Mit deinem eigenen Schlüssel gehen Anfragen von deinem Handy direkt an den Anbieter, den du ausgesucht hast. Deine Schlüssel liegen im iOS-Schlüsselbund oder in einem Speicher, den der Android Keystore schützt.",
      "Der Code steht unter der MIT-Lizenz öffentlich auf [GitHub](https://github.com/apoorvdarshan/fud-ai), du kannst ihn also selbst prüfen. Mehr dazu in der [Datenschutzrichtlinie](/privacy) (auf Englisch).",
    ] },
    { title: "Auch auf dem Computer", blocks: [
      "Für Mac und Windows gibt es ebenfalls eine [kostenlose App](/download) (Seite auf Englisch). Sie nutzt deine eigene KI und funktioniert für sich allein oder mit dem Tagebuch auf deinem Handy. Bisher gibt es sie nur auf Englisch.",
      "Unter Linux, oder wenn du gern im Terminal arbeitest, installierst du sie mit `npm install -g fud-ai`. Danach öffnet `fud-ai web` sie im Browser und `fud-ai tui` im Terminal.",
    ] },
  ],
  faqTitle: "Häufige Fragen",
  faqs: [
    ["Ist Fud AI kostenlos?", "Ja. Du kannst die Kalorienzähler-App kostenlos installieren. Sie zeigt keine Werbung, und ein Konto brauchst du nicht. Auch für die Nutzung mit deinem eigenen API-Schlüssel berechnet Fud AI nichts. Der KI-Anbieter kann dafür aber Geld verlangen."],
    ["Brauche ich einen API-Schlüssel?", "Nicht für alles. Barcodes, manuelle Eingabe und gespeicherte Mahlzeiten funktionieren ohne. Für Schätzungen der KI nimmst du deinen eigenen Schlüssel oder probierst die 3 kostenlosen Scans aus."],
    ["Wie genau ist Kalorienzählen per Foto?", "Es sind Schätzungen, keine Messwerte. Verstecktes Öl, Soßen und die Portionsgröße sind auf einem Foto schwer zu erkennen. Schreib eine Notiz dazu, wieg dein Essen ab, wenn es darauf ankommt, und korrigiere die Zahlen unter **Essen prüfen**, bevor du speicherst."],
    ["Kann ich Plus kostenlos testen?", "Nein, Plus hat keinen kostenlosen Probezeitraum. Ohne Abo bekommst du auf iPhone, iPad und Android einmalig 3 kostenlose KI-Scans, solange das gemeinsame Tageskontingent reicht. Plus ist optional, und für deinen eigenen Schlüssel berechnet Fud AI weiterhin nichts."],
    ["Gibt es die App auf Deutsch?", "Ja. Die Apps für iPhone, iPad und Android gibt es in 20 Sprachen, auch auf Deutsch. Die Version für den Computer ist bisher nur auf Englisch verfügbar."],
    ["Auf welchen Geräten läuft Fud AI?", "Auf dem iPhone ab iOS 17.6, auf dem iPad ab iPadOS 17.6 und auf Handys ab Android 8.0. Dazu kommt die App für Mac und Windows."],
  ],
  more: {
    title: "Weiterlesen",
    note: "Diese Seiten sind auf Englisch.",
    links: [
      "[Diese Seite auf Englisch](/free-ai-calorie-tracker), mit mehr Details dazu, was kostenlos ist",
      "[Kostenlosen Gemini-API-Schlüssel holen](/guides/gemini-api-key)",
      "[Fud AI für Mac und Windows](/download)",
      "[Essen scannen mit KI](/ai-food-scanner): Foto, Sprache und Barcode",
      "[Open-Source-Kalorienzähler](/open-source-calorie-tracker)",
      "[Datenschutzrichtlinie](/privacy) · [Nutzungsbedingungen](/terms)",
    ],
  },
  get: {
    title: "Fang mit deiner nächsten Mahlzeit an.",
    text: "Für iPhone und iPad ab iOS bzw. iPadOS 17.6 und für Android ab Version 8.0. Auch für [Mac und Windows](/download).",
    star: "Gib Fud AI einen Stern auf GitHub",
  },
};

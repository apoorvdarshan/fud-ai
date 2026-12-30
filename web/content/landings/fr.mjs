export default {
  updated: "2026-12-30",
  title: "Compteur de calories IA gratuit : photo, voix, code-barres",
  description: "Compteur de calories IA gratuit et open source pour iPhone, Android, Mac et Windows. Notez vos repas par photo, voix, texte ou code-barres. Sans pub ni compte.",
  heading: "Compteur de calories IA gratuit",
  lead: "**Fud AI** est un compteur de calories IA gratuit pour iPhone, iPad, Android, Mac et Windows. Prenez votre assiette en photo, scannez un code-barres, dites ou écrivez ce que vous avez mangé, puis vérifiez les chiffres avant d’enregistrer. L’app est open source, sans publicité, et ne demande pas de compte Fud AI.",
  facts: "Gratuit avec votre propre clé · Open source · Mis à jour le 30 décembre 2026",
  skip: "Aller au contenu",
  appStoreLabel: "Télécharger dans l’",
  playLabel: "Disponible sur",
  imageAlt: "Fud AI : « Just say what you ate » (dites simplement ce que vous avez mangé). Brulee, une glace rose qui parle, annonce 454 calories pour un toast à l’œuf et un latte, au-dessus de photos découpées de ramen, de toast, de latte et de pomme.",
  receipt: {
    label: "Ce que Fud AI vous facture, hors forfait facultatif",
    rows: [["Saisie à la main", "0 €"], ["Scans de codes-barres", "0 €"], ["Votre propre clé d’IA", "0 €*"], ["Coach, sport, widgets", "0 €"], ["Publicité", "aucune"]],
    total: ["Vous nous devez", "0 €"],
    foot: "*Votre fournisseur d’IA peut facturer, mais plusieurs ont une offre gratuite.",
  },
  sections: [
    { title: "Existe-t-il un compteur de calories IA gratuit ? Oui.", blocks: [
      "Avec l’option **Apporte ta propre clé**, vous choisissez un fournisseur d’IA et vous collez sa clé API dans Fud AI. Fud AI ne facture rien et ne limite pas votre utilisation. Le fournisseur, lui, a ses propres limites et peut facturer : consultez d’abord ses conditions.",
      { list: [
        "**Google Gemini** propose une offre gratuite pour certains modèles, comptes et régions, et vous pouvez créer une clé sans carte bancaire. Voici [comment obtenir une clé API Gemini gratuite](/guides/gemini-api-key) (en anglais).",
        "**OpenRouter** propose des modèles gratuits, avec un nombre de requêtes limité.",
        "**Votre ordinateur :** faites tourner un modèle chez vous avec Ollama.",
        "**Votre téléphone :** sur les appareils compatibles, l’IA peut tourner sur le téléphone lui-même, avec un modèle Gemma à télécharger ou avec Apple Intelligence.",
        "**Sans IA du tout :** les codes-barres, la saisie manuelle et les repas enregistrés fonctionnent sans clé.",
      ] },
    ] },
    { title: "3 scans IA gratuits, sans rien configurer", sun: true, blocks: [
      "Envie d’essayer d’abord ? Sans forfait, les apps iPhone, iPad et Android vous offrent 3 scans IA au total, par photo ou par texte, tant que le quota gratuit du jour, commun à tous les utilisateurs, n’est pas épuisé.",
      "Ensuite, utilisez gratuitement votre propre clé, ou prenez le forfait payant **Plus**, facultatif, avec lequel Fud AI fait tourner l’IA pour vous. Plus n’a pas d’essai gratuit.",
    ] },
    { title: "Comment enregistrer un repas", shot: { file: "food", alt: "La fiche d’un bol de yaourt avec sa photo, ses calories, ses macros et la portion" }, blocks: [
      { list: [
        "**Photo :** prenez votre repas en photo ou choisissez des images, puis ajoutez une note, par exemple « demi-portion » ou « cuit au beurre ». Avec votre propre clé, vous pouvez envoyer jusqu’à 10 photos à la fois (moins avec certains modèles) ; avec les scans gratuits, jusqu’à 3.",
        "**Code-barres :** scannez un produit emballé pour récupérer ses valeurs dans Open Food Facts, une base de données publique. Pas besoin de clé.",
        "**Voix ou texte :** dites ou écrivez « un jambon-beurre, une compote et un café crème ».",
        "**Saisie manuelle :** entrez les calories et les macros que vous connaissez déjà, ou reprenez un repas enregistré.",
      ] },
      "Chaque estimation de l’IA s’ouvre d’abord dans **Vérifier l’aliment**. Corrigez-y le nom, les grammes, les calories ou les nutriments. Une photo ne dit pas combien d’huile il y avait dans la poêle : mieux vaut jeter un œil avant d’enregistrer.",
    ] },
    { title: "Ajouter votre propre clé d’IA", blocks: [
      ["Installez Fud AI depuis l’App Store ou Google Play.", "Créez une clé chez votre fournisseur, par exemple [une clé Google Gemini gratuite](/guides/gemini-api-key) (guide en anglais).", "Dans **Réglages → Accès à l’IA**, réglez **Mode IA** sur **BYOK** (votre propre clé).", "Dans **Réglages → Modèles d’IA**, choisissez le fournisseur et le modèle, puis collez la clé.", "Pour essayer, analysez un repas et contrôlez le résultat dans **Vérifier l’aliment**."],
    ] },
    { title: "Pas seulement les calories", shot: { file: "progress", alt: "L’écran Progrès avec la courbe de poids, la ligne d’objectif et la prévision" }, blocks: [
      "Tout cela est inclus dans l’app mobile gratuite :",
      { list: [
        "Les protéines, les glucides, les lipides et plus de 30 autres nutriments, quand ces données sont disponibles",
        "Des objectifs personnels de calories et de macros, calculés avec des formules publiées",
        "Le poids, la masse grasse, l’eau et un minuteur de jeûne facultatif",
        "Un journal d’entraînement avec 877 exercices",
        "Coach, un chat IA qui répond à partir de votre propre journal (il lui faut une IA, par exemple avec votre clé)",
        "Des widgets, une app Apple Watch et la synchronisation facultative avec Apple Health (Santé) ou Health Connect",
      ] },
    ] },
    { title: "Votre journal reste sur votre appareil", blocks: [
      "Il n’y a pas de compte Fud AI, et Fud AI ne garde aucune copie de votre journal dans le cloud, sauf si vous connectez ChatGPT dans les réglages. Dans ce cas, notre serveur garde une copie chiffrée de vos repas, de votre eau et de vos objectifs des 90 derniers jours. L’app ne fait ni suivi publicitaire ni suivi comportemental. Avec votre propre clé, les requêtes vont directement de votre téléphone au fournisseur que vous avez choisi. Vos clés sont conservées dans le trousseau iOS ou dans un stockage protégé par l’Android Keystore.",
      "Le code est public sur [GitHub](https://github.com/apoorvdarshan/fud-ai), sous licence MIT : tout le monde peut le vérifier. Plus de détails dans la [politique de confidentialité](/privacy) (en anglais).",
    ] },
    { title: "Aussi sur votre ordinateur", blocks: [
      "Il existe aussi une [app gratuite pour Mac et Windows](/download) (page en anglais). Elle utilise votre propre IA et fonctionne seule ou avec le journal de votre téléphone. Pour l’instant, elle n’est disponible qu’en anglais.",
      "Sous Linux, ou si vous aimez le terminal, installez-la avec `npm install -g fud-ai`. Ensuite, `fud-ai web` l’ouvre dans le navigateur et `fud-ai tui` dans le terminal.",
    ] },
  ],
  faqTitle: "Questions fréquentes",
  faqs: [
    ["Fud AI est-il gratuit ?", "Oui. L’app s’installe gratuitement, sans publicité et sans compte. Fud AI ne facture rien non plus si vous utilisez votre propre clé API ; le fournisseur d’IA, lui, peut le faire."],
    ["Faut-il une clé API ?", "Pas pour tout. Les codes-barres, la saisie manuelle et les repas enregistrés fonctionnent sans clé. Pour les estimations de l’IA, utilisez votre propre clé ou essayez les 3 scans gratuits."],
    ["Le calcul de calories à partir d’une photo est-il fiable ?", "C’est une estimation, pas une mesure. L’huile cachée, les sauces et la taille des portions se voient mal sur une photo. Ajoutez une note, pesez les aliments quand c’est important et corrigez les chiffres dans Vérifier l’aliment avant d’enregistrer."],
    ["Le forfait Plus a-t-il un essai gratuit ?", "Non. Sans forfait, vous avez 3 scans IA gratuits au total, dans la limite du quota commun du jour. Plus est facultatif, et utiliser votre propre clé reste gratuit dans Fud AI."],
    ["L’app est-elle en français ?", "Oui. Sur iPhone, iPad et Android, l’app existe en 20 langues, dont le français. La version pour ordinateur est pour l’instant uniquement en anglais."],
    ["Sur quels téléphones Fud AI fonctionne-t-il ?", "Sur iPhone et iPad à partir d’iOS ou iPadOS 17.6, et sur les téléphones sous Android 8.0 ou version ultérieure."],
  ],
  more: {
    title: "Pour en savoir plus",
    note: "Ces pages sont en anglais.",
    links: [
      "[Cette page en anglais](/free-ai-calorie-tracker), avec plus de détails sur ce qui est gratuit",
      "[Obtenir une clé API Gemini gratuite](/guides/gemini-api-key)",
      "[Fud AI pour Mac et Windows](/download)",
      "[Scanner d’aliments par IA](/ai-food-scanner) : photo, voix et code-barres",
      "[Compteur de calories open source](/open-source-calorie-tracker)",
      "[Politique de confidentialité](/privacy) · [Conditions d’utilisation](/terms)",
    ],
  },
  get: {
    title: "Commencez par votre prochain repas.",
    text: "Pour iPhone et iPad à partir d’iOS ou iPadOS 17.6, et pour Android 8.0 ou version ultérieure. Aussi pour [Mac et Windows](/download).",
    star: "Mettre une étoile à Fud AI sur GitHub",
  },
};

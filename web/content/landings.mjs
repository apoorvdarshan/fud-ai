// The free calorie counter page in other languages. Each one is served at
// /<folder>/<slug>; its text is in content/landings/<folder>.mjs, and
// scripts/build-landings.mjs turns it into HTML. The English version is
// free-ai-calorie-tracker.html, which lists the same hreflang links.
export const english = "/free-ai-calorie-tracker";
export const landings = [
  { folder: "de", language: "de", locale: "de_DE", name: "Deutsch", slug: "ki-kalorienzaehler-kostenlos" },
  { folder: "es", language: "es", locale: "es_ES", name: "Español", slug: "contador-de-calorias-con-ia-gratis" },
  { folder: "fr", language: "fr", locale: "fr_FR", name: "Français", slug: "compteur-de-calories-ia-gratuit" },
  { folder: "id", language: "id", locale: "id_ID", name: "Bahasa Indonesia", slug: "penghitung-kalori-ai-gratis" },
  { folder: "it", language: "it", locale: "it_IT", name: "Italiano", slug: "contacalorie-ia-gratis" },
  { folder: "pl", language: "pl", locale: "pl_PL", name: "Polski", slug: "licznik-kalorii-ai-za-darmo" },
  { folder: "pt-br", language: "pt-BR", locale: "pt_BR", name: "Português (Brasil)", slug: "contador-de-calorias-com-ia-gratis" },
  { folder: "tr", language: "tr", locale: "tr_TR", name: "Türkçe", slug: "ucretsiz-yapay-zeka-kalori-sayaci" },
];
export const landingPath = ({ folder, slug }) => `/${folder}/${slug}`;

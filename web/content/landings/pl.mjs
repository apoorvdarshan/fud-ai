export default {
  updated: "2026-12-30",
  title: "Darmowy licznik kalorii AI: zdjęcie, głos i kod kreskowy",
  description: "Darmowy licznik kalorii AI na iPhone’a, Androida, Maca i Windowsa. Zrób zdjęcie posiłku, opisz go albo zeskanuj kod kreskowy. Bez reklam i bez konta.",
  heading: "Darmowy licznik kalorii AI",
  lead: "**Fud AI** to darmowy licznik kalorii AI na iPhone’a, iPada, Androida, Maca i Windowsa. Zrób zdjęcie posiłku, zeskanuj kod kreskowy albo po prostu powiedz lub napisz, co jesz. Zanim zapiszesz wpis, sprawdzisz wszystkie liczby. Aplikacja ma otwarty kod źródłowy, nie pokazuje reklam i nie wymaga konta Fud AI.",
  facts: "Za darmo z własnym kluczem · Open source · Aktualizacja: 30 grudnia 2026",
  skip: "Przejdź do treści",
  appStoreLabel: "Pobierz w",
  playLabel: "Pobierz z",
  imageAlt: "Fud AI i angielskie hasło „Just say what you ate” (po prostu powiedz, co było na talerzu). Brulee, różowa postać z lodów, mówi, że jajko na toście i latte to 454 kalorie. Na dole wycięte zdjęcia ramenu, tosta, latte i jabłka.",
  receipt: {
    label: "Ile płacisz Fud AI za główną aplikację",
    rows: [
      ["Wpisy ręczne", "0\u00a0zł"],
      ["Kody kreskowe", "0\u00a0zł"],
      ["Własny klucz AI", "0\u00a0zł*"],
      ["Trener, treningi, widżety", "0\u00a0zł"],
      ["Reklamy", "brak"],
    ],
    total: ["Do zapłaty", "0\u00a0zł"],
    foot: "*Dostawcy AI mogą pobierać opłaty, ale kilku z nich ma darmowy plan.",
  },
  sections: [
    { title: "Czy istnieje darmowy licznik kalorii AI? Tak.", blocks: [
      "Wystarczy opcja **Użyj własnego klucza**: wybierasz dostawcę AI i wklejasz w Fud AI jego klucz API. Fud AI nic za to nie pobiera i nie ogranicza liczby analiz. Dostawca ma jednak własne limity i może naliczać opłaty, więc najpierw sprawdź jego warunki.",
      { list: [
        "**Google Gemini** ma darmowy plan dla części modeli, kont i regionów, a do utworzenia klucza nie potrzeba karty płatniczej. Zobacz, [jak zdobyć darmowy klucz API Gemini](/guides/gemini-api-key) (po angielsku).",
        "**OpenRouter** udostępnia darmowe modele z limitami liczby zapytań.",
        "**Własny komputer:** uruchom model w Ollamie.",
        "**Sam telefon:** na obsługiwanych telefonach model może działać bezpośrednio na urządzeniu.",
        "**Zupełnie bez AI:** kody kreskowe, wpisy ręczne i zapisane posiłki działają bez klucza.",
      ] },
    ] },
    { title: "3 darmowe skany AI bez żadnej konfiguracji", sun: true, blocks: [
      "Wolisz najpierw spróbować? Bez wykupionego planu dostajesz jednorazowo 3 darmowe skany AI w aplikacji na iPhone’a, iPada i Androida. Możesz je wykorzystać na zdjęcia lub tekst, dopóki nie skończy się darmowa pula na dany dzień, wspólna dla wszystkich użytkowników.",
      "Potem możesz za darmo używać własnego klucza albo wybrać opcjonalny, płatny plan **Plus**, w którym Fud AI uruchamia AI za Ciebie. Plus nie ma darmowego okresu próbnego.",
    ] },
    { title: "Jak policzyć kalorie ze zdjęcia, opisu lub kodu kreskowego", shot: { file: "food", alt: "Wpis z miską jogurtu: zdjęcie, kalorie, makroskładniki i wielkość porcji" }, blocks: [
      { list: [
        "**Zdjęcie:** zrób zdjęcia posiłku albo wybierz gotowe i dodaj notatkę, na przykład „pół porcji” lub „smażone na maśle”. Z własnym kluczem wyślesz naraz do 10 zdjęć (niektóre modele przyjmują mniej), a w darmowym skanie do 3.",
        "**Kod kreskowy:** zeskanuj opakowanie, a aplikacja pobierze wartości odżywcze z Open Food Facts, publicznej bazy produktów. Klucz nie jest potrzebny.",
        "**Głos lub tekst:** powiedz albo napisz „schabowy z ziemniakami i mizerią, do tego szklanka kompotu”.",
        "**Wpis ręczny:** podaj kalorie i makroskładniki, które już znasz, albo użyj zapisanego posiłku.",
      ] },
      "Każdy wynik AI otwiera się najpierw na ekranie **Sprawdź jedzenie**. Możesz tam poprawić nazwę, gramaturę, kalorie i składniki odżywcze. Na zdjęciu nie widać, ile oleju trafiło na patelnię, więc warto rzucić okiem na liczby.",
    ] },
    { title: "Jak dodać własny klucz AI", blocks: [
      [
        "Zainstaluj Fud AI z App Store lub Google Play.",
        "Utwórz klucz u dostawcy AI, na przykład [darmowy klucz Google Gemini](/guides/gemini-api-key) (instrukcja po angielsku).",
        "Otwórz **Ustawienia → Dostęp do AI** i ustaw **Tryb AI** na **BYOK** (własny klucz).",
        "Przejdź do **Ustawienia → Modele AI**, wybierz dostawcę i model, a potem wklej klucz.",
        "Dodaj próbny posiłek i obejrzyj wynik na ekranie **Sprawdź jedzenie**.",
      ],
    ] },
    { title: "Nie tylko liczenie kalorii", shot: { file: "progress", alt: "Ekran postępów z wykresem wagi, linią celu i prognozą" }, blocks: [
      "To wszystko masz w darmowej aplikacji na telefon:",
      { list: [
        "białko, węglowodany, tłuszcz i ponad 30 innych składników odżywczych, jeśli są dostępne,",
        "indywidualne cele kalorii i makroskładników, obliczane według opublikowanych wzorów,",
        "zapisywanie wagi, tkanki tłuszczowej i wypitej wody oraz opcjonalny licznik czasu postu,",
        "dziennik treningów z 877 ćwiczeniami,",
        "Trenera, czyli czat z AI, który odpowiada na podstawie Twoich wpisów (potrzebuje AI, na przykład przez własny klucz),",
        "widżety, aplikację na Apple Watch i opcjonalną synchronizację z Apple Health lub Health Connect.",
      ] },
    ] },
    { title: "Dziennik zostaje na Twoim urządzeniu", blocks: [
      "W Fud AI nie ma logowania, a kopia dziennika nie trafia do żadnej chmury Fud AI, chyba że w ustawieniach połączysz aplikację z ChatGPT. Wtedy na naszym serwerze jest zaszyfrowana kopia posiłków, wody i celów z ostatnich 90 dni. W aplikacji nie ma śledzenia reklamowego ani śledzenia zachowań. Gdy używasz własnego klucza, zapytania trafiają z telefonu prosto do wybranego dostawcy. Same klucze są zapisane w pęku kluczy iOS albo w pamięci chronionej przez Android Keystore.",
      "Kod jest dostępny na [GitHubie](https://github.com/apoorvdarshan/fud-ai) na licencji MIT, więc każdy może go sprawdzić. Więcej przeczytasz w [polityce prywatności](/privacy) (po angielsku).",
    ] },
    { title: "Także na komputerze", blocks: [
      "Jest też [darmowa aplikacja na Maca i Windowsa](/download) (strona po angielsku). Korzysta z AI, które do niej podłączysz, i działa samodzielnie albo z dziennikiem z telefonu. Na razie jest tylko po angielsku.",
      "Masz Linuksa albo lubisz terminal? Zainstaluj Fud AI poleceniem `npm install -g fud-ai`. Potem `fud-ai web` otworzy aplikację w przeglądarce, a `fud-ai tui` w terminalu.",
    ] },
  ],
  faqTitle: "Najczęstsze pytania",
  faqs: [
    ["Czy Fud AI jest za darmo?", "Tak. To darmowa aplikacja do liczenia kalorii, bez reklam i bez zakładania konta. Za używanie własnego klucza API Fud AI też nic nie pobiera, ale opłaty może naliczać dostawca AI."],
    ["Czy potrzebuję klucza API?", "Nie do wszystkiego. Kody kreskowe, wpisy ręczne i zapisane posiłki działają bez niego. Do szacunków AI użyj własnego klucza albo wypróbuj 3 darmowe skany."],
    ["Czy kalorie ze zdjęcia są dokładne?", "To szacunki, a nie pomiary. Na zdjęciu trudno ocenić ukryty tłuszcz, sosy i wielkość porcji. Dodaj notatkę, zważ jedzenie, gdy zależy Ci na dokładności, i popraw liczby na ekranie Sprawdź jedzenie, zanim zapiszesz wpis."],
    ["Czy Plus ma darmowy okres próbny?", "Nie. Bez planu dostajesz jednorazowo 3 darmowe skany AI, dopóki nie skończy się wspólna dla wszystkich pula na dany dzień. Plus jest opcjonalny, a korzystanie z własnego klucza pozostaje w Fud AI darmowe."],
    ["Czy aplikacja jest po polsku?", "Tak. Aplikacje na iPhone’a, iPada i Androida działają w 20 językach, także po polsku. Wersja na komputer jest na razie tylko po angielsku."],
    ["Na jakich telefonach działa Fud AI?", "Na iPhonie i iPadzie z systemem iOS lub iPadOS 17.6 albo nowszym oraz na telefonach z Androidem 8.0 lub nowszym."],
  ],
  more: {
    title: "Przeczytaj też",
    note: "Te strony są po angielsku.",
    links: [
      "[Ta strona po angielsku](/free-ai-calorie-tracker), z dokładniejszym opisem tego, co jest za darmo",
      "[Jak zdobyć darmowy klucz API Gemini](/guides/gemini-api-key)",
      "[Fud AI na Maca i Windowsa](/download)",
      "[Skaner jedzenia AI](/ai-food-scanner): zdjęcie, głos i kod kreskowy",
      "[Licznik kalorii open source](/open-source-calorie-tracker)",
      "[Polityka prywatności](/privacy) · [Warunki korzystania](/terms)",
    ],
  },
  get: {
    title: "Zacznij od najbliższego posiłku.",
    text: "Na iPhone’a i iPada z systemem iOS lub iPadOS 17.6 albo nowszym oraz na telefony z Androidem 8.0 lub nowszym. Także na [Maca i Windowsa](/download).",
    star: "Daj Fud AI gwiazdkę na GitHubie",
  },
};

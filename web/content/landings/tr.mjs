export default {
  updated: "2026-12-30",
  title: "Ücretsiz yapay zeka kalori sayacı: fotoğraf, ses ve barkod",
  description: "iPhone, Android, Mac ve Windows için açık kaynaklı, ücretsiz yapay zeka kalori sayacı. Öğünlerinizi fotoğraf, ses, metin veya barkodla kaydedin. Reklamsız, hesapsız.",
  heading: "Ücretsiz yapay zekâ kalori sayacı",
  lead: "**Fud AI**; iPhone, iPad, Android, Mac ve Windows için ücretsiz bir yapay zekâ kalori sayacı. Yemeğinizin fotoğrafını çekin, barkod okutun, ne yediğinizi söyleyin ya da yazın; kaydetmeden önce değerlere bir göz atın. Uygulama açık kaynaklı, reklam içermiyor ve Fud AI hesabı gerektirmiyor.",
  facts: "Kendi anahtarınızla ücretsiz · Açık kaynaklı · Son güncelleme: 30 Aralık 2026",
  skip: "İçeriğe geç",
  appStoreLabel: "Ücretsiz indirin",
  playLabel: "Ücretsiz indirin",
  imageAlt: "Fud AI: “Just say what you ate.” (Ne yediğinizi söylemeniz yeter.) Pembe dondurma karakteri Brulee, kızarmış ekmek üstü yumurta ile lattenin 454 kalori olduğunu söylüyor. Altında ramen, kızarmış ekmek, latte ve elma fotoğrafları var.",
  receipt: {
    label: "Ana uygulama için Fud AI’ın aldığı ücret",
    rows: [["Elle kayıt", "0 ₺"], ["Barkod okutma", "0 ₺"], ["Kendi AI anahtarınız", "0 ₺*"], ["Koç, antrenman, widget", "0 ₺"], ["Reklam", "yok"]],
    total: ["Bize borcunuz", "0 ₺"],
    foot: "*Yapay zekâ sağlayıcınız ücret alabilir; bazılarının ücretsiz katmanı var.",
  },
  sections: [
    { title: "Ücretsiz yapay zekâ kalori sayacı var mı? Evet, var.", blocks: [
      "**Kendi Anahtarını Kullan** seçeneğiyle bir yapay zekâ sağlayıcısı seçer, oradan aldığınız API anahtarını Fud AI’a yapıştırırsınız. Fud AI bunun için para almaz, kullanımınıza da sınır koymaz. Ancak sağlayıcı ücret alabilir ve kendi limitlerini uygular; başlamadan önce bunlara bakın.",
      { list: [
        "**Google Gemini:** Uygun modeller, hesaplar ve bölgeler için ücretsiz bir katmanı var. Anahtar oluştururken kredi kartı gerekmiyor. Adım adım anlatım: [ücretsiz Gemini API anahtarı alma](/guides/gemini-api-key) (İngilizce).",
        "**OpenRouter:** İstek sınırı olan ücretsiz modeller sunuyor.",
        "**Kendi bilgisayarınız:** Ollama ile bilgisayarınızda bir model çalıştırabilirsiniz.",
        "**Telefonunuz:** Desteklenen telefonlarda doğrudan cihazda çalışan bir model kullanabilirsiniz.",
        "**Yapay zekâ olmadan:** Barkod, elle giriş ve kayıtlı öğünler için anahtar gerekmez.",
      ] },
    ] },
    { title: "Anahtar almadan 3 ücretsiz AI taraması", sun: true, blocks: [
      "Önce bir denemek mi istiyorsunuz? Aboneliğiniz yoksa iPhone, iPad ve Android uygulamalarında fotoğraf ve metin için bir kereye mahsus 3 ücretsiz AI taramanız var. Bunları, tüm kullanıcıların paylaştığı günlük ücretsiz kota dolmadığı sürece kullanabilirsiniz. Sonrasında kendi anahtarınızla ücretsiz devam edin ya da isterseniz ücretli **Plus** planına geçin; Plus’ta yapay zekâyı sizin için Fud AI çalıştırır. Plus’ın ücretsiz deneme süresi yok.",
    ] },
    { title: "Öğün nasıl kaydedilir?", shot: { file: "food", alt: "Fotoğrafı, kalorisi, makroları ve porsiyonuyla kaydedilmiş bir kâse yoğurt" }, blocks: [
      { list: [
        "**Fotoğraf:** Yemeğinizin fotoğrafını çekin veya galeriden seçin; isterseniz “yarım porsiyon” ya da “tereyağında kızartıldı” gibi bir not ekleyin. Kendi anahtarınızla tek seferde en fazla 10 fotoğraf gönderebilirsiniz (bazı modeller daha azını kabul eder). Ücretsiz taramalarda sınır 3 fotoğraf.",
        "**Barkod:** Paketli ürünün barkodunu okutun. Değerler, herkese açık ürün veritabanı Open Food Facts’ten gelir. Anahtar gerekmez.",
        "**Ses veya metin:** “Bir kâse mercimek çorbası, iki dilim ekmek ve bir ayran” deyin ya da yazın.",
        "**Elle giriş:** Bildiğiniz kalori ve makro değerlerini kendiniz yazın veya kayıtlı bir öğünü yeniden kullanın.",
      ] },
      "Yapay zekânın her tahmini önce **Yiyeceği Gözden Geçir** ekranında açılır. Yemeğin adını, gramajını, kalorisini ve besin değerlerini burada değiştirebilirsiniz. Pilava ne kadar yağ konduğu fotoğraftan anlaşılmaz; o yüzden değerlere bir bakmakta fayda var.",
    ] },
    { title: "Kendi yapay zekâ anahtarınızı ekleyin", blocks: [
      ["Fud AI’ı App Store’dan veya Google Play’den yükleyin.", "Seçtiğiniz sağlayıcıdan bir anahtar alın, örneğin [ücretsiz bir Google Gemini anahtarı](/guides/gemini-api-key) (İngilizce anlatım).", "**Ayarlar → Yapay Zekâ Erişimi** bölümünde **Yapay Zekâ Modu** ayarını **BYOK** (kendi anahtarınız) yapın.", "**Ayarlar → Yapay zekâ modelleri** bölümünde sağlayıcıyı ve modeli seçip anahtarı yapıştırın.", "Deneme olarak bir öğün ekleyin ve sonucu **Yiyeceği Gözden Geçir** ekranında kontrol edin."],
    ] },
    { title: "Kalori takibinden fazlası", shot: { file: "progress", alt: "Kilo grafiği, hedef çizgisi ve kilo tahminiyle İlerleme ekranı" }, blocks: [
      "Bunların hepsi ücretsiz telefon uygulamasında var:",
      { list: [
        "Protein, karbonhidrat, yağ ve veri varsa 30’dan fazla besin öğesi daha",
        "Yayımlanmış formüllerle hesaplanan, size özel kalori ve makro hedefleri",
        "Kilo, vücut yağı ve su takibi, isteğe bağlı oruç zamanlayıcısı",
        "877 egzersizli antrenman günlüğü",
        "Koç: kendi kayıtlarınıza bakarak yanıt veren yapay zekâ sohbeti (yapay zekâ gerektirir; kendi anahtarınızı kullanabilirsiniz)",
        "Araç takımları (widget), Apple Watch uygulaması ve isterseniz Apple Sağlık veya Health Connect ile eşitleme",
      ] },
    ] },
    { title: "Günlüğünüz cihazınızda kalır", blocks: [
      "Fud AI’a üye olmanız veya giriş yapmanız gerekmez. Ayarlardan ChatGPT’yi bağlamadığınız sürece Fud AI, günlüğünüzün bulutta bir kopyasını tutmaz. Bağlarsanız son 90 gündeki yemeklerinizin, suyunuzun ve hedeflerinizin şifreli bir kopyası sunucumuzda saklanır. Kendi anahtarınızı kullandığınızda istekler telefonunuzdan doğrudan seçtiğiniz sağlayıcıya gider. Anahtarlarınız iOS Anahtar Zinciri’nde veya Android Keystore ile korunan depolama alanında saklanır. Kod, MIT lisansıyla [GitHub’da](https://github.com/apoorvdarshan/fud-ai) herkese açık; isteyen inceleyebilir. Ayrıntılar [gizlilik politikasında](/privacy) (İngilizce).",
    ] },
    { title: "Bilgisayarda da kullanın", blocks: [
      "[Mac ve Windows için de ücretsiz bir uygulama](/download) var (sayfa İngilizce). Kendi yapay zekânızı kullanır; tek başına da çalışır, telefonunuzdaki günlükle birlikte de. Şimdilik yalnızca İngilizce.",
      "Linux kullanıyorsanız veya terminalde çalışmayı seviyorsanız `npm install -g fud-ai` komutuyla kurun. Sonra `fud-ai web` uygulamayı tarayıcıda, `fud-ai tui` ise terminalde açar.",
    ] },
  ],
  faqTitle: "Sık sorulan sorular",
  faqs: [
    ["Fud AI ücretsiz mi?", "Evet. Fud AI’ı yüklemek ücretsizdir; reklam yoktur, hesap da gerekmez. Kendi API anahtarınızı kullanmak için de Fud AI’a bir şey ödemezsiniz, ancak yapay zekâ sağlayıcısı kullanım için ücret alabilir."],
    ["API anahtarı şart mı?", "Her şey için değil. Barkod, elle giriş ve kayıtlı öğünler anahtarsız çalışır. Yapay zekâ tahminleri için kendi anahtarınızı kullanın veya 3 ücretsiz taramayı deneyin."],
    ["Fotoğraftan kalori hesaplama ne kadar doğru?", "Sonuçlar ölçüm değil, tahmindir. Yemeğin içindeki yağı, sosu ve porsiyonun büyüklüğünü fotoğraftan anlamak zordur. Not ekleyin, önemli olduğunda yiyeceği tartın ve kaydetmeden önce değerleri Yiyeceği Gözden Geçir ekranında düzeltin."],
    ["Plus’ın ücretsiz denemesi var mı?", "Hayır. Aboneliğiniz yoksa, ortak günlük kota dolmadığı sürece bir kereye mahsus 3 ücretsiz AI taraması yapabilirsiniz. Plus isteğe bağlıdır; kendi anahtarınızla kullanım ücretsiz kalır."],
    ["Uygulama Türkçe mi?", "Evet. iPhone, iPad ve Android uygulamaları Türkçe dahil 20 dilde kullanılabilir. Bilgisayar sürümü şimdilik yalnızca İngilizce."],
    ["Hangi cihazlarda çalışır?", "iOS veya iPadOS 17.6 ve sonrasını kullanan iPhone ve iPad’lerde, Android 8.0 ve sonrasını kullanan telefonlarda çalışır."],
  ],
  more: {
    title: "Daha fazla bilgi",
    note: "Bu sayfalar İngilizce.",
    links: [
      "[Bu sayfanın İngilizcesi](/free-ai-calorie-tracker): nelerin ücretsiz olduğunu daha ayrıntılı anlatır",
      "[Ücretsiz Gemini API anahtarı alma](/guides/gemini-api-key)",
      "[Mac ve Windows için Fud AI](/download)",
      "[Yapay zekâ ile yemek tarama](/ai-food-scanner): fotoğraf, ses ve barkod",
      "[Açık kaynaklı kalori takibi](/open-source-calorie-tracker)",
      "[Gizlilik politikası](/privacy) · [Kullanım koşulları](/terms)",
    ],
  },
  get: {
    title: "Bir sonraki öğününüzle başlayın.",
    text: "iOS veya iPadOS 17.6 ve sonrasını kullanan iPhone ve iPad’ler ile Android 8.0 ve sonrasını kullanan telefonlar için. [Mac ve Windows](/download) sürümü de var.",
    star: "Fud AI’a GitHub’da yıldız verin",
  },
};

export default {
  updated: "2026-12-27",
  title: "Penghitung kalori AI gratis: foto, suara, dan barcode",
  description: "Fud AI adalah penghitung kalori AI gratis untuk iPhone, Android, Mac, dan Windows. Catat makanan lewat foto, suara, teks, atau barcode. Tanpa iklan, tanpa akun.",
  heading: "Penghitung kalori AI gratis",
  lead: "**Fud AI** adalah penghitung kalori AI gratis untuk iPhone, iPad, Android, Mac, dan Windows. Foto makananmu, scan barcode, atau ceritakan apa yang kamu makan lewat suara atau teks, lalu periksa angkanya sebelum disimpan. Aplikasinya open source, tanpa iklan, dan tidak perlu akun Fud AI. Aplikasi ini tidak tersedia dalam bahasa Indonesia, tetapi bisa dipakai dalam bahasa Inggris.",
  facts: "Gratis dengan kunci API sendiri · Open source · Diperbarui 27 Desember 2026",
  skip: "Langsung ke isi",
  appStoreLabel: "Download di",
  playLabel: "Dapatkan di",
  imageAlt: "Fud AI: “Just say what you ate” (cukup sebutkan apa yang kamu makan). Brulee, karakter es krim merah muda, berkata bahwa roti panggang dengan telur dan segelas latte berisi 454 kalori, di atas potongan foto ramen, roti panggang, latte, dan apel.",
  receipt: {
    label: "Biaya Fud AI untuk aplikasi utama",
    rows: [["Catat manual", "Rp0"], ["Scan barcode", "Rp0"], ["Pakai kunci AI sendiri", "Rp0*"], ["Coach, olahraga, widget", "Rp0"], ["Iklan", "tidak ada"]],
    total: ["Bayar ke kami", "Rp0"],
    foot: "*Penyedia AI bisa mengenakan biaya, tetapi beberapa punya paket gratis.",
  },
  sections: [
    { title: "Adakah penghitung kalori AI yang gratis? Ada.", blocks: [
      "Lewat opsi **Bring Your Own Key** (pakai kunci sendiri), kamu memilih penyedia AI lalu menempelkan kunci API-nya di Fud AI. Fud AI tidak memungut biaya untuk ini dan tidak membatasi pemakaiannya. Penyedia AI punya batas sendiri dan bisa mengenakan biaya, jadi cek dulu ketentuannya.",
      { list: [
        "**Google Gemini** punya paket gratis untuk model, akun, dan wilayah yang memenuhi syarat. Membuat kuncinya tidak perlu kartu kredit. Lihat [cara mendapatkan kunci API Gemini gratis](/guides/gemini-api-key) (dalam bahasa Inggris).",
        "**OpenRouter** menyediakan model gratis dengan batas pemakaian.",
        "**Komputermu sendiri:** jalankan model AI dengan Ollama.",
        "**Langsung di ponsel:** ponsel yang mendukung bisa memakai model yang berjalan di perangkat itu sendiri.",
        "**Tanpa AI sama sekali:** barcode, catatan manual, dan makanan tersimpan bisa dipakai tanpa kunci.",
      ] },
      "Karena aplikasinya tidak berbahasa Indonesia, nama menu dan tombol di halaman ini ditulis dalam bahasa Inggris, sama seperti di aplikasi.",
    ] },
    { title: "3 scan AI gratis, tanpa perlu mengatur apa pun", sun: true, blocks: [
      "Mau coba dulu? Kalau kamu tidak berlangganan, aplikasi di iPhone, iPad, dan Android memberi total 3 scan AI gratis untuk foto dan teks, selama jatah gratis harian yang dibagi dengan pengguna lain masih ada. Setelah itu, pakai kuncimu sendiri secara gratis, atau pilih paket berbayar **Plus** kalau kamu ingin AI-nya dijalankan oleh Fud AI. Plus bersifat opsional dan tidak punya masa uji coba gratis.",
    ] },
    { title: "Cara menghitung kalori makanan dengan Fud AI", shot: { file: "food", alt: "Catatan semangkuk yogurt lengkap dengan foto, kalori, makro, dan porsinya" }, blocks: [
      { list: [
        "**Foto:** ambil atau pilih foto makananmu, lalu tambahkan catatan seperti “nasinya setengah porsi” atau “ayamnya digoreng tepung”. Dengan kunci sendiri kamu bisa mengirim sampai 10 foto sekaligus (beberapa model menerima lebih sedikit), sedangkan dengan scan gratis sampai 3 foto.",
        "**Barcode:** scan makanan kemasan untuk mengambil nilai gizinya dari Open Food Facts, basis data produk yang terbuka untuk umum. Tidak perlu kunci.",
        "**Suara atau teks:** ceritakan makananmu dengan kata-kata sendiri, misalnya “sepiring nasi putih, sepotong ayam goreng, tempe orek, dan es teh manis”.",
        "**Catat manual:** ketik kalori dan makro yang sudah kamu tahu, atau pakai lagi makanan yang pernah kamu simpan.",
      ] },
      "Setiap perkiraan dari AI dibuka dulu di **Review Food**, halaman untuk memeriksa makanan sebelum disimpan. Di sana kamu bisa mengubah nama, berat dalam gram, kalori, dan zat gizinya. Foto tidak bisa menunjukkan berapa banyak minyak di wajan atau santan di kuah, jadi luangkan waktu sebentar untuk memeriksa angkanya.",
    ] },
    { title: "Cara memasang kunci AI sendiri", blocks: [
      ["Pasang Fud AI dari App Store atau Google Play.", "Buat kunci API di penyedia pilihanmu, misalnya [kunci gratis dari Google Gemini](/guides/gemini-api-key).", "Buka **Settings → AI Access**, lalu atur **AI Mode** ke **BYOK** (kunci milikmu sendiri).", "Buka **Settings → AI Models**, pilih penyedia dan modelnya, lalu tempelkan kuncinya.", "Coba catat satu makanan dan periksa hasilnya di **Review Food**."],
    ] },
    { title: "Bukan cuma pelacak kalori", shot: { file: "progress", alt: "Halaman Progress dengan grafik berat badan, garis target, dan perkiraan ke depan" }, blocks: [
      "Semua ini ada di aplikasi ponsel, gratis:",
      { list: [
        "Protein, karbohidrat, lemak, dan lebih dari 30 zat gizi lain, kalau datanya tersedia",
        "Target kalori dan makro pribadi, dihitung dengan rumus yang sudah dipublikasikan",
        "Berat badan, lemak tubuh, air minum, dan timer puasa opsional",
        "Catatan olahraga dengan 877 gerakan",
        "Coach, chat AI yang menjawab berdasarkan catatanmu sendiri (perlu AI, misalnya lewat kuncimu)",
        "Widget, aplikasi Apple Watch, dan sinkronisasi opsional dengan Apple Health atau Health Connect",
      ] },
    ] },
    { title: "Catatan makananmu tetap di perangkatmu", blocks: [
      "Fud AI tidak meminta login dan tidak menyimpan salinan catatanmu di cloud miliknya. Kalau kamu memakai kunci sendiri, permintaan ke AI dikirim dari ponselmu langsung ke penyedia yang kamu pilih. Kuncimu disimpan di iOS Keychain atau di penyimpanan yang dilindungi Android Keystore.",
      "Kodenya terbuka di [GitHub](https://github.com/apoorvdarshan/fud-ai) dengan lisensi MIT, jadi siapa pun bisa memeriksanya. Selengkapnya ada di [kebijakan privasi](/privacy) (dalam bahasa Inggris).",
    ] },
    { title: "Bisa juga di komputer", blocks: [
      "Ada [aplikasi gratis untuk Mac dan Windows](/download) (halaman berbahasa Inggris). Aplikasi ini memakai AI yang kamu siapkan sendiri, dan bisa dipakai tanpa ponsel atau bersama catatan di ponselmu. Tampilannya hanya dalam bahasa Inggris.",
      "Kalau kamu memakai Linux atau lebih suka terminal, pasang dengan `npm install -g fud-ai`. Setelah itu, `fud-ai web` membukanya di browser dan `fud-ai tui` di terminal.",
    ] },
  ],
  faqTitle: "Pertanyaan yang sering diajukan",
  faqs: [
    ["Apakah Fud AI gratis?", "Ya. Fud AI bisa dipasang gratis, tanpa iklan, dan tanpa akun. Fud AI juga tidak memungut biaya kalau kamu memakai kunci API sendiri, tetapi penyedia AI bisa mengenakan biaya."],
    ["Apakah aplikasinya tersedia dalam bahasa Indonesia?", "Tidak. Aplikasi untuk iPhone, iPad, dan Android tersedia dalam 19 bahasa, termasuk bahasa Inggris, tetapi tidak dalam bahasa Indonesia. Versi komputernya hanya dalam bahasa Inggris."],
    ["Apakah saya perlu kunci API?", "Tidak selalu. Barcode, catatan manual, dan makanan tersimpan bisa dipakai tanpa kunci. Untuk perkiraan dari AI, pakai kuncimu sendiri atau coba dulu 3 scan gratis."],
    ["Seberapa akurat kalori dari foto?", "Angkanya adalah perkiraan, bukan hasil pengukuran. Minyak, santan, saus, dan ukuran porsi sulit terlihat di foto. Tambahkan catatan, timbang makanan kalau angkanya penting, dan perbaiki di Review Food sebelum disimpan."],
    ["Apakah Plus punya masa uji coba gratis?", "Tidak. Tanpa berlangganan, kamu mendapat total 3 scan AI gratis, selama jatah harian yang dibagi dengan pengguna lain masih ada. Plus bersifat opsional, dan memakai kunci sendiri tetap gratis di Fud AI."],
    ["Bisa dipakai di ponsel apa saja?", "iPhone dan iPad dengan iOS atau iPadOS 17.6 ke atas, serta ponsel dengan Android 8.0 ke atas."],
  ],
  more: {
    title: "Baca juga",
    note: "Halaman-halaman ini berbahasa Inggris.",
    links: [
      "[Halaman ini dalam bahasa Inggris](/free-ai-calorie-tracker), dengan penjelasan lebih rinci tentang apa saja yang gratis",
      "[Cara mendapatkan kunci API Gemini gratis](/guides/gemini-api-key)",
      "[Fud AI untuk Mac dan Windows](/download)",
      "[Pemindai makanan dengan AI](/ai-food-scanner): foto, suara, dan barcode",
      "[Pelacak kalori open source](/open-source-calorie-tracker)",
      "[Kebijakan privasi](/privacy) · [Ketentuan](/terms)",
    ],
  },
  get: {
    title: "Mulai dari makanan berikutnya.",
    text: "Untuk iPhone dan iPad dengan iOS atau iPadOS 17.6 ke atas, dan Android 8.0 ke atas. Tersedia juga untuk [Mac dan Windows](/download).",
    star: "Beri bintang untuk Fud AI di GitHub",
  },
};

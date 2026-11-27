# Saki - Hafif Android Müzik Çalar Tasarım ve Mimari Dokümanı

**Saki**, Android ekosistemi için geliştirilecek; düşük sistem kaynağı tüketen, batarya dostu, minimalist ve sadece ses (audio-first) deneyimine odaklanan yerel bir müzik çalar uygulamasıdır.

---

## 1. Temel Felsefe ve Hedefler
* **Hafiflik (Lightweight):** Gereksiz animasyonlardan, ağır kütüphanelerden ve karmaşık menülerden arındırılmış yüksek performanslı yapı.
* **Saf Müzik Odağı:** Yalnızca yerel ses dosyalarına (MP3 vb.) odaklanan, dikkat dağıtmayan kullanıcı deneyimi.
* **Batarya ve RAM Dostu:** Arka planda çalışırken minimum kaynak tüketen optimize edilmiş servis mimarisi.

---

## 2. Bilgi Mimarisi ve Ekran Akışı

Uygulama, kullanıcının tek elle ve hızla gezinebileceği **3 ana sekme** ve akıcı bir oynatıcı yapısı üzerine kuruludur:

### A. Ana Sekmeler (Bottom Navigation)
1. **Şarkılar (Tracks):**
   * Cihaz hafızasındaki ses dosyalarının listesi.
   * Anlık filtreleme yapan üst arama çubuğu.
   * Uzun listelerde hızlı gezinme sağlayan A-Z kaydırma çubuğu (Fast Scroller).
2. **Sanatçılar / Albümler:**
   * Ses dosyalarının meta verilerine göre otomatik gruplandığı keşif alanı.
3. **Çalma Listeleri (Playlists):**
   * **Otomatik Listeler:** *Favoriler* (kalp ikonu ile eklenenler) ve *Son Çalınanlar*.
   * **Kullanıcı Listeleri:** Kullanıcının kendi oluşturduğu, düzenleyebildiği özel listeler.

### B. Oynatıcı Deneyimi
* **Mini Oynatıcı (Mini Player):** Liste ekranlarında gezinirken ekranın alt kısmında sabit duran, şarkı adı, mini kapak ve oynat/duraklat butonu barındıran ince kontrol şeridi.
* **Tam Ekran Oynatıcı (Now Playing):** Mini oynatıcıya dokunulduğunda yukarı doğru açılan ana kontrol ekranı:
  * Büyük albüm kapağı (kapaksız dosyalar için minimalist gradient ve nota ikonu).
  * Şarkı adı, sanatçı bilgisi ve Favorilere Ekle (Kalp) butonu.
  * İlerleme çubuğu (Seekbar) ve geçen/kalan süre göstergeleri.
  * Karıştır (Shuffle), Döngü (Repeat), Önceki/Sonraki parça ve büyük Oynat/Duraklat butonları.

### C. Arka Plan ve Sistem Entegrasyonu
* **Bildirim ve Kilit Ekranı Kontrolleri:** Uygulama kapalıyken veya ekran kilitliyken medya kontrol kartı üzerinden oynatma yönetimi.
* **Donanım Etkileşimi:** Kulaklık bağlantısı kesildiğinde oynatmanın otomatik duraklatılması.

---

## 3. Görsel Kimlik ve Tema (Dark Mode UI)

OLED ekranlarda pil tasarrufu sağlamak ve loş ortamlarda göz konforunu korumak için katmanlı bir **Koyu Tema** benimsenmiştir:

* **Ana Arka Plan:** Derin kömür grisi (`#121212` / `#18181B`).
* **Yüzeyler ve Kartlar:** Arka plandan ayrışan mat koyu gri (`#222228`).
* **Vurgu Rengi (Accent Color):** Enerjik ve modern tekil vurgu rengi (Örn: Mint Yeşili `#10B981` veya Pastel Turuncu `#F97316`).
* **Tipografi:** Yüksek kontrastlı okunabilirlik için birincil metinlerde saf beyaz (`#FFFFFF`), ikincil bilgilerde soluk gri (`#9CA3AF`).

---

## 4. Yazılım Mimarisi: MVVM + Repository

Uygulamanın kararlı, test edilebilir ve modüler olması için **MVVM (Model-View-ViewModel) + Repository** deseni kullanılacaktır:

* **UI Katmanı (View & ViewModel):** Arayüz sadece veriyi gösterir. `ViewModel` ise ekran döndürme gibi durumlarda veriyi korur ve kullanıcı etkileşimlerini yönetir.
* **Repository Katmanı:** Cihaz hafızasından gelen dosyalar ile yerel veritabanındaki çalma listelerini birleştirip tek bir merkezden UI katmanına sunar.
* **Servis Katmanı:** Müzik oynatma motorunu arayüzden bağımsız olarak arka planda (`Foreground Service`) çalıştırır.

---

## 5. Teknoloji Yığını (Tech Stack)

| Katman | Teknoloji / Kütüphane | Seçim Nedeni |
| :--- | :--- | :--- |
| **Programlama Dili** | **Kotlin** | Modern, güvenli (Null-safety) ve Coroutines ile asenkron işlemlerde yüksek performans. |
| **Arayüz (UI)** | **Jetpack Compose** | Az kodla akıcı animasyonlar, hızlı liste performansı ve kolay koyu tema yönetimi. |
| **Medya Motoru** | **Media3 (ExoPlayer)** | Android'in resmi medya kütüphanesi; arka plan servisi ve kilit ekranı kontrolleriyle tam uyum. |
| **Yerel Veritabanı** | **Room Database** | Çalma listeleri, favoriler ve dinleme geçmişini cihazda hızlı ve güvenli saklamak için. |
| **Dosya Tarama** | **MediaStore API** | Harici kütüphanelere ihtiyaç duymadan cihazdaki ses dosyalarını en hafif yolla okumak için. |
| **Durum Yönetimi** | **ViewModel + StateFlow** | Arayüz ile veri katmanı arasında anlık ve tepkisel (reactive) senkronizasyon sağlamak için. |
# Saki

Android için hafif, **yalnızca yerel ses dosyalarıyla** çalışan müzik çalar. Streaming, hesap ya da reklam yok; ağ izni bile istemez. Sade bir arayüzü var ve ağır kütüphaneler ya da animasyonlar kullanmaz.

## Özellikler

- **Kütüphane:** Şarkılar telefondaki ses kayıtlarından (MediaStore) okunur; dosya eklenip silindikçe liste kendiliğinden güncellenir. MP3, AAC, M4A, FLAC, WAV, OGG ve Opus desteklenir.
- **Klasör gezgini:** Şarkılara klasör klasör göz atılır, bir klasörün tamamı tek dokunuşla çalınır. Ayarlar'dan yalnızca belirli klasörlerin taranması seçilebilir.
- **Sanatçılar ve albümler:** Her biri kendi şarkı listesine açılır.
- **Çalma listeleri:** Kullanıcı listeleri oluşturulup yeniden adlandırılabilir, sıraları değiştirilebilir. Favoriler ve Son Çalınanlar listeleri kendiliğinden oluşur.
- **Oynatma:** Arka planda çalar; bildirim ve kilit ekranından kontrol edilir. Kulaklık çıkınca durur. Karıştırma ve tekrar modları, "sıradaki olarak çal" ve "sıraya ekle" var. Uygulama kapanıp açılınca son sıra ve konum geri gelir.
- **Ekolayzer:** 5 bant (60 Hz – 14 kHz, ±12 dB) ve Düz / Bas / Vokal / Tiz hazır ayarları. Değişiklikler çalarken anında duyulur.
- **Şarkı sözleri:** Şarkının yanındaki `.lrc` / `.txt` dosyası Now Playing ekranında gösterilir.
- **Uyku zamanlayıcısı:** 15–60 dakika sonra ya da çalan şarkı bitince durdurur.
- **İstatistikler:** Haftalık, aylık ve yıllık en çok dinlenen şarkılar ve sanatçılar.
- **Android Auto:** Kütüphanede gezinme, arama ve kaldığı yerden devam etme.
- **Dil:** İngilizce ve Türkçe. Arayüz yalnızca koyu temada.

## Derleme

Gereksinimler:

- JDK 17 veya üstü
- Android SDK (compileSdk 35)
- Android 8.0 (API 26) veya üstü bir cihaz

Debug APK'yi derleyip bağlı telefona yüklemek için (Windows):

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Linux/macOS'ta `./gradlew :app:assembleDebug` kullanılır. SDK yolu `local.properties` dosyasında (`sdk.dir=...`) ya da `ANDROID_HOME` ortam değişkeninde belirtilmelidir.

Android Auto gözatma testleri, bağlı bir cihaz ya da emülatör gerektirir:

```powershell
.\gradlew.bat :app:connectedDebugAndroidTest
```

## Teknolojiler

Kotlin, Jetpack Compose (Material 3), Media3 (ExoPlayer + MediaLibraryService), Room. Mimari MVVM + Repository; bağımlılıklar elle bağlanır, DI kütüphanesi kullanılmaz.

Ayrıntılı mimari notları [saki.md](saki.md) ve [AGENTS.md](AGENTS.md) dosyalarındadır.

## İzinler

- `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (Android 12 ve altı): ses dosyalarını listelemek için.
- `POST_NOTIFICATIONS` (Android 13+): oynatma bildirimi için.
- `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: arka planda çalma için.

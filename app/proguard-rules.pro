# Saki release (R8) kuralları.
#
# Media3, Room, Coil ve Compose kendi "consumer" R8 kurallarını AAR içinde
# taşır; burada geniş `-keep` kuralları gerekmez. Eskiden duran
# `-keep class androidx.media3.** { *; }` tüm Media3'ü budamadan tutuyordu.
#
# Manifest'te adı geçen sınıflar (PlaybackService, SakiWidgetProvider,
# MainActivity) AGP tarafından otomatik korunur.

# Kotlin meta verisi olmadan derlenen eski bağımlılıkların uyarılarını sustur.
-dontwarn org.jetbrains.annotations.**

# PulseDNS — Intra Tarzı Android DoH (DNS-over-HTTPS) & WireGuard VPN Uygulaması

PulseDNS, Android cihazlarda hem **Intra tarzı yalnızca şifreli DNS (DoH)** korumasını hem de resmi **WireGuard tam VPN tünelini** tek bir modern Kotlin + Jetpack Compose uygulamasında birleştirir.

## Özellikler

### 1. Şifreli DNS Modu (Intra Mimarisi — DoH)
- **Yalnızca DNS Yönlendirmesi:** Sanal DNS IP adresi (`10.111.222.2/32` ve isteğe bağlı IPv6 `fd00:1:fd00:1:fd00:1:fd00:2/128`) dışında hiçbir internet trafiği VPN tünelinden geçmez; normal Wi-Fi / mobil veri hızınız korunur.
- **Hazır DoH Sunucuları:** Cloudflare, Google Public DNS, Quad9, AdGuard DNS, Cloudflare Güvenlik + özel RFC 8484 `https://` sunucuları.
- **Bootstrap IP Desteği:** DoH sunucularının alan adları İSS DNS'ine bağımlı kalmadan doğrudan IP üzerinden çözümlenebilir.
- **Canlı Gecikme Testi:** Tek dokunuşla gerçek DNS sorgusu gönderip yanıt süresini (ms) ölçer.

### 2. Tam VPN Modu (WireGuard — `com.wireguard.android:tunnel`)
- **Resmi `GoBackend` WireGuard Motoru:** Tüm cihaz trafiğini uçtan uca şifreli WireGuard tünelinden yönlendirir.
- **Kolay Yapılandırma İçe Aktarma:**
  - `.conf` dosyası seçerek içe aktarma
  - Kamera ile **QR kod** tarama
  - Yapılandırma metnini doğrudan yapıştırma
- **Ücretsiz ve Güvenli Sağlayıcılarla Uyumlu:** Proton VPN Free (sınırsız ücretsiz WireGuard `.conf` / QR), Cloudflare WARP (`wgcf`) veya kendi VPS/router WireGuard sunucularınızla sorunsuz çalışır.
- **Canlı Trafik Sayaçları:** İndirilen (RX), gönderilen (TX) veri miktarı ve bağlantı süresi.

### 3. Ortak Özellikler
- **Hızlı Ayarlar Kutucuğu (Quick Settings Tile):** Bildirim panelinden seçili modu (DoH veya WireGuard) tek dokunuşla açıp kapatma.
- **Her Zaman Açık VPN (Always-On) Uyumluluğu** ve kalıcı durum bildirimi.

## Derleme ve Çalıştırma

### Android Studio ile
1. Android Studio'da **File -> Open** menüsünden `PulseDNS` klasörünü seçin.
2. Gradle senkronizasyonunun tamamlanmasını bekleyin (JDK 17+ ve Android SDK 35 gerekir).
3. Gerçek bir Android cihaz veya emülatör (API 26+) seçip **Run** düğmesine basın.

### Komut Satırından
```bash
# Birim testlerini çalıştır
./gradlew testDebugUnitTest

# Debug APK oluştur
./gradlew assembleDebug
```
Oluşturulan APK `app/build/outputs/apk/debug/app-debug.apk` yolunda yer alır.

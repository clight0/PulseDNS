# PulseDNS — Intra Tarzı Android DoH (DNS-over-HTTPS) Uygulaması

PulseDNS, Android cihazlardaki tüm DNS sorgularını yerel bir `VpnService` tüneli üzerinden yakalayıp **DNS-over-HTTPS (RFC 8484)** ile şifreleyen, Kotlin ve Jetpack Compose ile geliştirilmiş açık kaynaklı bir Android uygulamasıdır.

## Özellikler

- **Yalnızca DNS Yönlendirmesi (Intra Mimarisi):** Sanal DNS IP adresi (`10.111.222.2/32` ve isteğe bağlı IPv6 `fd00:1:fd00:1:fd00:1:fd00:2/128`) dışında hiçbir internet trafiği VPN tünelinden geçmez; normal Wi-Fi / mobil veri hızınız korunur.
- **Hazır Şifreli DNS Sunucuları (DoH):**
  - Cloudflare (`https://cloudflare-dns.com/dns-query`)
  - Google Public DNS (`https://dns.google/dns-query`)
  - Quad9 (`https://dns.quad9.net/dns-query`)
  - AdGuard DNS (`https://dns.adguard-dns.com/dns-query`)
  - Cloudflare Güvenlik (`https://security.cloudflare-dns.com/dns-query`)
- **Bootstrap IP Desteği:** Hazır ve özel DoH sunucularının kendi alan adları İSS DNS'ine bağımlı kalmadan doğrudan IP üzerinden çözümlenebilir.
- **Özel DoH Sunucusu Ekleme ve Canlı Gecikme Testi:** İstediğiniz RFC 8484 `https://` sunucusunu ekleyip tek dokunuşla gerçek DNS sorgusu göndererek yanıt süresini (ms) ölçebilirsiniz.
- **Canlı İstatistikler ve Hızlı Ayarlar Kutucuğu (Quick Settings Tile):** Bildirim panelinden tek dokunuşla açıp kapatma, toplam sorgu sayısı, ortalama gecikme ve bağlantı süresi göstergesi.
- **Her Zaman Açık VPN (Always-On) Desteği:** Android sistem VPN ayarlarından otomatik yeniden başlatma uyumluluğu.

## Mimari Özeti

```
app/src/main/java/com/pulsedns/app/
├── MainActivity.kt               # Edge-to-edge Compose Activity + VPN & bildirim izni akışı
├── PulseDnsApp.kt                # NotificationChannel + DataStore başlatma
├── model/DnsServer.kt            # Sunucu modelleri, hazır profiller, URL/IP doğrulayıcılar
├── data/DnsPreferencesRepository.kt # Jetpack DataStore tercih ve özel sunucu depolama
├── net/
│   ├── IpPacket.kt               # Saf Kotlin IPv4/IPv6 + UDP paket ayrıştırıcı & checksum üretici
│   ├── DnsMessage.kt             # RFC 1035 DNS wire-format ayrıştırıcı, test sorgusu ve SERVFAIL
│   └── DohClient.kt              # HTTP/2 OkHttp RFC 8484 DoH istemcisi + bootstrap DNS çözücü
├── vpn/
│   ├── DnsVpnService.kt          # Foreground VpnService + eşzamanlı TUN okuma/yazma döngüsü
│   ├── VpnStateHolder.kt         # Servis, Tile ve UI arasında reaktif StateFlow köprüsü
│   └── DnsTileService.kt         # Android Hızlı Ayarlar (Quick Settings) kutucuğu
└── ui/
    ├── MainViewModel.kt          # Canlı sunucu değiştirme, test ve doğrulama mantığı
    ├── MainScreen.kt             # Material 3 Jetpack Compose arayüzü
    └── theme/                    # Koyu/Açık Material 3 tema ve renk paleti
```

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

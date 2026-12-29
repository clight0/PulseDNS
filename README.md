# PulseDNS — Intra Tarzı Android DoH (DNS-over-HTTPS) & WireGuard VPN

PulseDNS, Android cihazlarda hem **Intra tarzı şifreli DNS (DoH)** korumasını hem de **WireGuard tam VPN tünelini** (tek dokunuşla ücretsiz Cloudflare WARP profili oluşturma dahil) tek bir modern Kotlin + Jetpack Compose uygulamasında birleştirir.

## Özellikler

### 1. Şifreli DNS Modu (Açılışta İlk Sekme — DoH)
- Uygulama her açıldığında doğrudan **Şifreli DNS** bölümüyle açılır; ikinci sekmede **Tam VPN (WireGuard)** yer alır.
- Sanal DNS IP adresi (`10.111.222.2/32` ve isteğe bağlı IPv6 `fd00:1:fd00:1:fd00:1:fd00:2/128`) dışında hiçbir internet trafiği VPN tünelinden geçmez.
- Hazır sunucular: Cloudflare, Google Public DNS, Quad9, AdGuard DNS, Cloudflare Güvenlik + özel RFC 8484 `https://` URL + Bootstrap IP + canlı gecikme testi.

### 2. Tam VPN Modu (İkinci Sekme — Çift Motor)
- **OpenVPN over TCP 443 (Varsayılan / Önerilen):** Standart HTTPS (TCP 443) trafiği gibi görünerek UDP engelleyen kısıtlı ağlardan geçer. Canlı ücretsiz, hesapsız **VPNGate TCP 443** sunucularını otomatik getirir ve kendi `.ovpn` dosyalarınızı içe aktarmayı destekler.
- **UDP (AmneziaWG / Cloudflare WARP):** Hesap veya dış link gerekmeden cihazınıza özel X25519 anahtarı üretilip Cloudflare WARP'a kaydedilir; düşük hız ve DPI gizleme (`Jc`/`Jmin`/`Jmax`) ayarlarıyla çalışır.
- `.conf` dosyası, kamera ile **QR kod** tarama veya metin yapıştırma desteği + gerçek HTTP 204 bağlantı testi.

### 3. Duyuru Panosu & Admin Paneli (`announcements.json`)
- `clight0/acik-artirma` projesindeki yapı ile aynı GitHub destekli duyuru ve yönetim sistemi:
  - Üst çubuktaki duyuru simgesinde okunmamış sayısı rozeti
  - **Admin** düğmesiyle GitHub Personal Access Token (`Contents: Read & Write`) girişi (anahtar **yalnızca cihazınızda** saklanır, kaynak kodda yer almaz)
  - Duyuru gönderme / silme (`Duyuru`, `Güncelleme`, `Etkinlik`, `Önemli`, üstte sabitleme, girişte otomatik popup)
  - Kontrollü **Güncelleme Bildirimi** (sürüm, zorunlu/isteğe bağlı, güncelleme notu ve doğrudan APK indirme)

### 4. Kalıcı Release İmzası
- Tüm sürümler GitHub Actions Secrets üzerinde saklanan tek bir Release keystore (`RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`) ile imzalanır.
- Böylece yeni APK'lar verileriniz silinmeden eski sürümün üzerine doğrudan kurulur.

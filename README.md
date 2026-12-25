# NFC Tool (genel amaçlı NFC okuma/yazma uygulaması)

Bu proje, NFC etiket/kart okuma, okunabilen verileri gösterme/kaydetme ve
kaydedilen veriyi boş/yazılabilir bir etikete yazma işlevi olan basit bir
Android uygulamasıdır. "NFC Tools" gibi genel amaçlı uygulamalara benzer;
kilitli/şifreli (örn. DESFire) kartları kıramaz, sadece okunabilen verilerle
çalışır ve kartın donanım UID'sini değiştirmez.

## Telefondan APK'yı GitHub Actions ile derletme (bilgisayar gerekmez)

1. **GitHub hesabı aç** (yoksa) — github.com üzerinden telefon tarayıcısından
   ücretsiz kayıt olunur.

2. **Yeni bir repo (depo) oluştur**
   - GitHub ana sayfasında sağ üstteki **+** → **New repository**
   - İsim ver (örn. `nfc-tool`), **Public** seç, "Create repository" de.

3. **Bu klasördeki tüm dosyaları o repoya yükle**
   - Repo sayfasında **Add file → Upload files**
   - Bu ZIP'in içindeki TÜM dosya ve klasörleri (gizli `.github` klasörü
     dahil!) sürükleyip bırak veya seç.
   - ⚠️ `.github` klasörünü telefon dosya uygulamasında göremeyebilirsin
     çünkü gizli bir klasördür. GitHub'ın web yükleme arayüzüne klasörü
     bir ZIP içinden sürüklersen genelde hepsini birden alır; olmazsa
     bilgisayar olmadan `.github/workflows/android.yml` dosyasını GitHub
     web arayüzünde **Add file → Create new file** ile elle de
     oluşturabilirsin (bu ZIP'teki içeriği kopyala-yapıştır yeterli).
   - "Commit changes" de.

4. **Derlemenin otomatik başlamasını bekle**
   - Repo sayfasında üstteki **Actions** sekmesine gir.
   - "Build APK" adlı bir çalışma (workflow run) otomatik başlamış
     olmalı (dosyaları yükleyince tetiklenir). Birkaç dakika sürer.
   - Yeşil tik ✅ görünce derleme tamamlanmış demektir.

5. **APK'yı indir**
   - O çalışmaya tıkla, en altta **Artifacts** bölümünde
     `nfc-tool-debug-apk` göreceksin, ona dokun → indirilir (ZIP içinde
     `app-debug.apk`).
   - İndirilen ZIP'i telefonunun dosya yöneticisinden aç, `.apk` dosyasını
     kur (telefon "bilinmeyen kaynaklardan yükleme" izni isteyebilir —
     sadece bu kurulum için izin ver).

## Kullanım

- Uygulamayı aç, telefonun arkasını karta/etikete yaklaştır.
- Okunabilen bloklar ekranda listelenir.
- "Veriyi Kaydet" ile son okunan veriyi telefonda saklar.
- "Boş Etikete Yaz" ile, sonradan okutacağın BOŞ/yazılabilir bir etikete
  kaydedilen veriyi yazmayı dener (UID değiştirilmez, sadece veri alanları).

## Sınırlamalar

- Şifreli/kilitli sektörler ve DESFire gibi gelişmiş kartlar okunamaz.
- Ulaşım/apartman sisteminin merkezi sunucu kontrolü varsa, veri aynı olsa
  bile sistem kabul etmeyebilir.

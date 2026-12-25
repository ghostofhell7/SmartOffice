# Smart Office by Andrian

## Arsitektur
- Kotlin + Jetpack Compose + Material 3: UI ringkas, dynamic color, mode gelap otomatis.
- DOCX/XLSX: baca dan ubah XML di dalam ZIP secara langsung. Ringan, dan bagian yang tidak disentuh tetap ada. Apache POI tidak dipakai karena berat dan rewel di Android.
- PDF: `PdfRenderer` (tampil), `PdfDocument` (buat), PdfBox-Android (ekstrak teks).
- Semua diproses di perangkat, tanpa server.

## Struktur
    .github/workflows/build-apk.yml
    settings.gradle.kts
    build.gradle.kts
    gradle.properties
    app/build.gradle.kts
    app/src/main/AndroidManifest.xml
    app/src/main/java/com/dokumenku/app/Docs.kt          (model, editor, konverter)
    app/src/main/java/com/dokumenku/app/MainActivity.kt  (UI)

## Upload dari HP
1. Buat repo baru di github.com (buka dalam "Situs desktop" bila menu tidak muncul).
2. Ekstrak ZIP di HP.
3. Untuk tiap berkas: Add file > Create new file, ketik path lengkap (tanda "/" membuat folder), tempel isinya, Commit.
4. Buat workflow paling akhir agar build pertama tidak gagal.
5. Tab Actions > Build APK > buka run > Artifacts > unduh DokumenKu (ZIP). Pasang `app-debug.apk`.
6. Rilis: Releases > Draft a new release > tag `v0.1` > Publish.

## Signing release
Tanpa secret, APK release tidak ditandatangani (tidak bisa dipasang). Di Termux:

    pkg install openjdk-17
    keytool -genkeypair -v -keystore release.jks -alias dokumenku -keyalg RSA -keysize 2048 -validity 10000
    base64 -w0 release.jks

Simpan di Settings > Secrets and variables > Actions: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Cadangkan keystore dan jangan commit ke repo.

## Batasan (jujur)
- Editor Word: teks per paragraf, B/I/U/S, cari-ganti. Mengubah teks paragraf yang punya format campuran membuatnya mengikuti format potongan pertama. Tab/baris baru di paragraf itu bisa bergeser. Format belum dipratinjau di layar.
- Excel: pratinjau formula hanya SUM/AVERAGE/MIN/MAX atas satu rentang; formula lain (mis. IF) tersimpan dan dihitung oleh Excel. Format angka belum ditampilkan.
- PDF: baru baca dan zoom.
- Konversi: hanya teks. PDF hasil ekspor berisi teks yang bisa dipilih.
- PDF ke DOCX/XLSX tidak bisa setia 100%: PDF menyimpan posisi huruf, bukan paragraf atau tabel. PDF hasil pindaian butuh OCR (ML Kit). Untuk layout akurat perlu layanan server/SDK komersial (mis. Adobe PDF Services, Aspose), dengan biaya dan dokumen keluar dari HP.

## Roadmap
- MVP (ini): buka, edit dasar, simpan, konversi teks.
- v1.0: undo/redo, autosave dan riwayat versi, pratinjau format, warna/highlight/alignment/list, tabel dan gambar, tambah/hapus baris-kolom, sort/filter, freeze header, format mata uang, IF, anotasi dan tanda tangan PDF, pencarian lintas file, template.
- Pro: scanner + OCR, merge/split/kompresi PDF, password dan watermark, konversi layout akurat via backend opsional.

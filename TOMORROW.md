# SkyPhone — konteks untuk besok

## Status terakhir

- Branch `main`.
- Commit sebelum pekerjaan ini: `c3c3285`.
- MainActivity sudah bisa di-scroll vertikal. Kontrol di bawah `Confirm tap` tidak lagi terpotong.
- Target clickable sudah bisa terdeteksi dan tampil sebagai cache dari app target.
- `Show overlay panel` berhasil menampilkan panel kecil di atas app target.
- Masalah aktif: tombol `Confirm` di overlay kadang menghasilkan `Target changed or click failed; no action performed`, padahal kontrol target masih terlihat.
- Contoh tes: Samsung Calculator. Target cache bisa terbaca, tetapi node yang tersimpan kadang merupakan node induk berlabel sama dengan bounds besar. Saat live, node tombol sebenarnya punya bounds berbeda.
- Accessibility service sering restart/disable setelah install ulang. Pastikan service aktif sebelum tes.
- `imgdebug/` untracked. Jangan commit.

## Perubahan yang baru dibuat

- Click/text action sekarang membawa `label` dan `bounds` selain fingerprint.
- Confirm mencoba fingerprint exact lebih dulu.
- Jika fingerprint gagal, action mencari node live dengan label sama lalu memilih bounds terdekat dari bounds cache.
- Editable text memakai fallback pencarian serupa.
- Logging `SkyPhoneAccess` ditambah untuk diagnosis service, cache, inspect, dan Confirm.
- Build debug berhasil. APK sudah ter-install pada Samsung dan service sempat aktif.

## Tes pertama besok

1. Pastikan Accessibility service SkyPhone aktif.
2. Buka Calculator atau Samsung Notes.
3. Kembali ke SkyPhone.
4. Tekan `Inspect clickable controls`.
5. Pilih kontrol aman.
6. Tekan `Show overlay panel`.
7. Pastikan target app terlihat dan panel muncul.
8. Tekan `Confirm`.
9. Cek apakah aksi benar-benar terjadi, misalnya angka Calculator masuk atau tombol navigasi membuka halaman.
10. Jika gagal, ambil log:

```bash
adb logcat -d -s SkyPhoneAccess
```

## Hal yang perlu dicek

- Apakah `activeOtherRoot()` memilih root target yang benar saat overlay aktif.
- Apakah node live memakai label sama tetapi bounds berubah karena status bar, inset, atau scroll.
- Apakah `performAction(ACTION_CLICK)` mengembalikan `false` pada node Samsung walau node clickable.
- Apakah target yang dipilih sebenarnya container/display node, bukan tombol actionable.
- Jangan longgarkan pencocokan menjadi label-only tanpa bounds guard untuk kontrol sensitif atau label duplikat.

## Batas aksi

- Jangan tes tombol hapus, bayar, kirim, password, OTP, CAPTCHA, atau aksi destruktif.
- Confirm tetap manual.
- Jangan commit `imgdebug/`.
- Jangan push perubahan baru sebelum tes manual Confirm lulus.

## Langkah lanjutan setelah click lulus

1. Tes set-text pada catatan dummy `TEST-123` lewat overlay.
2. Pastikan password field tetap dikecualikan.
3. Hapus logging verbose atau turunkan ke log minimum setelah bug selesai.
4. Perbarui `HANDOVER.md`.
5. Build, install, tes manual, commit, lalu push ke `main`.

## PR Gate 4 tambahan untuk besok

- **Input text:** validasi end-to-end pada Samsung Notes dummy. Buka field editable, kembali ke SkyPhone, pilih field, isi teks uji, tekan `Show overlay panel`, lalu tekan `Confirm` dari overlay. Pastikan teks benar-benar berubah. Jangan aktifkan password/sensitive field.
- **AI tool-calling:** belum dibuat. Rancang jalur aman agar AI hanya mengusulkan action terstruktur, lalu pengguna tetap melihat preview dan menekan Confirm. Jangan beri AI eksekusi langsung tanpa konfirmasi.
- **Back action:** masih paused. Investigasi target window dan behavior saat app berpindah background; aktifkan hanya setelah tes manual aman.
- **Background stability / Gate 5:** belum dikerjakan. Cek service restart, cache target, overlay cleanup, reinstall/force-stop, dan kembali ke target app.
- Setelah setiap PR lulus: update `HANDOVER.md`, build/install, tes manual Samsung, commit, push `main`.

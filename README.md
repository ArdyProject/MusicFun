# MusicFun Player (`MUSICFUN`) — Native Android Source

- **Package Name**: `com.funmusic.ardy`
- **Version**: `1.0_2026.ArdyMusicFun`
- **Developer**: ARDY LASRO GANDA SIHOMBING (`ArdyProject` / `ardysihombing2006@gmail.com`)

## Cara Build Debug APK dengan GitHub Actions Runner Bawaan

1. Ekstrak arsip `.zip` ini ke folder proyek Anda.
2. Buat repository baru di GitHub, lalu *push* seluruh isi folder ini (termasuk folder `.github/workflows/android-debug.yml`) ke branch `main`.
3. Buka tab **Actions** di GitHub repository Anda.
4. Workflow **Build MusicFun Debug APK** akan berjalan otomatis menggunakan runner bawaan `ubuntu-latest`, mengeksekusi `gradle assembleDebug`, memverifikasi ukuran APK **< 20 MB**, dan menghasilkan artifact `MusicFunPlayer-1.0_2026.ArdyMusicFun-debug` (`app-debug.apk`).

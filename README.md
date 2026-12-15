# MieStorage

Lihat apa yang makan ruang storan dalam bar piksel berwarna, tekan satu jenis untuk lihat fail terbesar, dan bersihkan cache serta Trash.

## Muat turun

Ambil versi terkini di **[Releases](../../releases/latest)**:

| Platform | Fail |
|---|---|
| Android 11+ | `MieStorage-Android.apk` |
| Windows 10/11 | `MieStorage-Windows.exe` |
| Linux (Debian, Ubuntu, Cutefish) | `MieStorage-Linux.deb` |

## Struktur projek

- `app/`: app Android (Kotlin + Jetpack Compose). Buka folder utama ini dalam Android Studio.
- `desktop/index.html`: antara muka yang dikongsi oleh Windows dan Linux.
- `desktop/windows/`: versi Windows (Python + pywebview).
- `desktop/linux/`: versi Linux (Python + GTK WebKit) dan skrip pakej `.deb`.

Setiap push ke `main` membina ketiga-tiga versi secara automatik dan menerbitkannya ke Releases.

## Nota Android

- Saiz app dan cache perlu kebenaran **Akses penggunaan**.
- Android tidak membenarkan app lain mengosongkan cache app lain sekali tekan, jadi MieStorage membuka halaman Settings app tersebut.

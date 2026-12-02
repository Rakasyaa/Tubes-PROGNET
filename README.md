# LOVE MUSIC — Live Music Streaming & Real-Time Chat

Aplikasi desktop berbasis Java untuk live audio streaming dan live chat real-time menggunakan **Java TCP Socket**, **Multithreading (`ExecutorService`)**, dan **Stream (`InputStream` / `OutputStream`)**.

> **Status Pengembangan Saat Ini:** Tahap 1–3 (Project Setup, TCP Socket Server & Client, serta Multithreading Multi-Client) telah selesai dan teruji. Implementasi protokol binary packet, Live Chat room, Audio Streaming, dan Java Swing GUI akan dilanjutkan pada tahap berikutnya.

---

## Struktur Project

```text
pom.xml
src/
├── main/java/com/lovemusic/
│   ├── Main.java                 # Entry point CLI (server, client, test)
│   ├── network/
│   │   └── SocketManager.java    # Konfigurasi ServerSocket, Client Socket, IP LAN, cleanup
│   ├── server/
│   │   ├── MusicServer.java      # TCP Server dual-port (Control 5000 & Audio 5001) + ExecutorService
│   │   ├── ClientHandler.java    # Thread handler per client (Runnable)
│   │   └── ClientManager.java    # Manajemen daftar client thread-safe (ConcurrentHashMap)
│   ├── client/
│   │   └── MusicClient.java      # TCP Client dual-port + background receiver thread
│   ├── audio/                    # (Tahap 5–6: AudioCapture, AudioPlayer, AudioBuffer, dll.)
│   ├── chat/                     # (Tahap 4: ChatMessage, ChatManager)
│   ├── model/                    # (Tahap 4: User, Room, TrackInfo)
│   └── ui/                       # (Tahap 8: Java Swing Dark Mode GUI)
└── test/java/com/lovemusic/
    └── ConnectionTest.java       # Integration test JUnit 5 untuk multi-client & disconnect
```

---

## Arsitektur Port TCP

| Port | Fungsi |
| :--- | :--- |
| **5000** | Channel **Control & Chat** (handshake, status koneksi, pesan teks/kontrol) |
| **5001** | Channel **Audio Streaming** (koneksi TCP terpisah per client, ditautkan via `clientId`) |

Server melakukan bind ke `0.0.0.0` sehingga otomatis dapat menerima koneksi baik melalui `localhost` (`127.0.0.1`) maupun IP LAN/Wi-Fi.

---

## Prasyarat

- **JDK 17 atau lebih baru** (teruji pada OpenJDK 24 dengan target kompilasi `--release 17`).
- **Apache Maven** (opsional untuk Tahap 1–3 karena kode tahap fondasi hanya memakai Java Standard Library; disarankan dipasang sebelum Tahap 4–5 untuk dependency Gson & JLayer).

---

## Cara Kompilasi

### Opsi A — Menggunakan Maven (jika `mvn` terpasang)
```powershell
mvn compile
```

### Opsi B — Menggunakan `javac` langsung (tanpa perlu Maven di Tahap 1–3)
```powershell
New-Item -ItemType Directory -Force -Path target\classes | Out-Null
$sources = Get-ChildItem -Path src\main\java -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
javac --release 17 -encoding UTF-8 -d target\classes $sources
```

---

## Cara Menjalankan Server dan Client

### 1. Menjalankan Server (Laptop 1)
```powershell
java -cp target\classes com.lovemusic.Main server
```
Atau dengan port kustom (`controlPort` `audioPort`):
```powershell
java -cp target\classes com.lovemusic.Main server 5000 5001
```
Saat berjalan, server akan menampilkan daftar **IP LAN Aktif** (misalnya `192.168.5.251`) yang dapat dipakai oleh laptop lain.

### 2. Menjalankan Client di Laptop yang Sama (`localhost`)
Buka 2 terminal terpisah untuk menguji 2 client secara bersamaan:

**Terminal Client 1:**
```powershell
java -cp target\classes com.lovemusic.Main client localhost 5000 5001 Streamer1
```

**Terminal Client 2:**
```powershell
java -cp target\classes com.lovemusic.Main client localhost 5000 5001 Viewer1
```

### 3. Menjalankan Client dari Laptop Lain (Jaringan Wi-Fi/LAN yang Sama)
Ganti `<IP_SERVER>` dengan IP LAN yang tampil di console server (misal `192.168.5.251`):
```powershell
java -cp target\classes com.lovemusic.Main client 192.168.5.251 5000 5001 ViewerLaptop2
```

> **Catatan Windows Firewall (Pengujian Antar Laptop):**
> Jika laptop lain gagal terhubung (*Connection timed out*), pastikan kedua laptop berada di jaringan Wi-Fi/LAN yang sama dan izinkan port TCP **5000** & **5001** (atau aplikasi `java.exe`) pada Windows Defender Firewall di laptop Server.

### Perintah Interaktif di Client (Tahap 1–3)
- `PING` — menguji respons server (`PONG`).
- `WHO` — melihat daftar seluruh client yang sedang terhubung beserta status channel audio (`linked`).
- `NAME <nama_baru>` — mengubah nama tampilan client.
- `<pesan bebas>` — mengirim pesan broadcast ke seluruh client aktif.
- `EXIT` — memutus koneksi dengan aman.

---

## Cara Menjalankan Pengujian Otomatis (2 Client Bersamaan)

Jalankan mode `test` untuk memverifikasi koneksi dual-port, multithreading 2 client, broadcast, dan ketahanan terhadap disconnect:

```powershell
# Pengujian melalui localhost
java -cp target\classes com.lovemusic.Main test localhost

# Pengujian melalui IP LAN (ganti dengan IP Wi-Fi/LAN laptop Anda)
java -cp target\classes com.lovemusic.Main test 192.168.5.251
```

Jika Maven sudah terpasang, Anda juga dapat menjalankan integration test JUnit 5:
```powershell
mvn test
```

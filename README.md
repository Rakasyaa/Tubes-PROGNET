# LOVE MUSIC — Live Music Streaming & Real-Time Chat

Aplikasi desktop berbasis Java untuk menyiarkan musik (MP3/WAV) maupun suara microphone secara langsung melalui jaringan LAN/Wi-Fi, dilengkapi Live Chat real-time dan GUI Java Swing Dark Mode.

Dibuat untuk tugas mata kuliah **Pemrograman Internet** dengan implementasi langsung tiga materi wajib:
1. **Socket Programming** (`ServerSocket`, `Socket`, 2 port TCP terpisah: `5000` & `5001`, binary framing protocol).
2. **Multithreading** (`ExecutorService`, `Thread`, `Runnable`, `ConcurrentHashMap`, `ArrayBlockingQueue`, Swing EDT).
3. **Stream** (`InputStream`, `OutputStream`, `BufferedInputStream`, `BufferedOutputStream`, `DataInputStream`, `DataOutputStream`, `AudioInputStream`).

---

## Struktur Folder (Ringkas di bawah `src/`)

```text
pom.xml
lib/
└── jlayer-1.0.1.jar            # MP3 Decoder (JLayer)
src/
├── Main.java                   # Entry point (GUI / server / test)
├── network/
│   ├── SocketManager.java      # Konfigurasi TCP Socket & deteksi IP LAN
│   ├── PacketType.java         # 16 tipe packet (1 byte)
│   ├── Packet.java             # Struktur packet [TYPE][LENGTH][PAYLOAD]
│   └── PacketCodec.java        # Encode/Decode biner (readFully) + JSON sederhana
├── model/
│   ├── User.java               # Username & Role (LIVESTREAMER / VIEWER)
│   ├── Room.java               # Data Live Room & daftar viewer (ConcurrentHashMap)
│   └── TrackInfo.java          # Info lagu / sumber audio
├── chat/
│   ├── ChatMessage.java        # Format JSON pesan Live Chat
│   └── ChatManager.java        # Riwayat chat singkat per room
├── server/
│   ├── MusicServer.java        # Dual-port TCP Server (5000 Control, 5001 Audio)
│   ├── ClientHandler.java      # Handler per client (Runnable)
│   ├── ClientManager.java      # Daftar client aktif (ConcurrentHashMap)
│   └── RoomManager.java        # Manajemen room, broadcast chat & audio
├── audio/
│   ├── AudioBuffer.java        # Format PCM 44.1kHz Stereo + bounded buffer
│   ├── FileAudioSource.java    # Baca file WAV & decode MP3 (JLayer) + real-time pacing
│   ├── MicrophoneSource.java   # Tangkap suara mic via TargetDataLine
│   ├── AudioCapture.java       # Thread capture (Music/Mic) + 4-byte sequence number
│   └── AudioPlayer.java        # Pemutar PCM via SourceDataLine + volume + buffering
├── client/
│   ├── MusicClient.java        # TCP Client dual-port (5000 & 5001)
│   ├── ChatReceiver.java       # Thread penerima paket Control & Chat (Port 5000)
│   └── AudioReceiver.java      # Thread penerima paket Audio PCM (Port 5001)
└── ui/
    ├── LoginFrame.java         # Halaman Login (+ tombol Start Local Server)
    ├── HomeFrame.java          # Daftar Live Room, Create Live, Join Live
    ├── StreamerFrame.java      # Kontrol Music/Mic Mode, Start/Stop Live, Live Chat
    └── ViewerFrame.java        # Audio Player, indikator buffering, volume, Live Chat
```

---

## Cara Kompilasi & Menjalankan

### 1. Kompilasi (PowerShell)
```powershell
New-Item -ItemType Directory -Force -Path target\classes | Out-Null
$sources = Get-ChildItem -Path src -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
javac --release 17 -encoding UTF-8 -cp "lib\jlayer-1.0.1.jar" -d target\classes $sources
```
*(Jika Maven terpasang, cukup jalankan `mvn compile`.)*

### 2. Menjalankan Server (Laptop 1)
Bisa lewat terminal:
```powershell
java -cp "target\classes;lib\jlayer-1.0.1.jar" Main server
```
Atau langsung klik tombol **Start Local Server** pada halaman Login GUI. Server otomatis mencetak **IP LAN** (contoh `192.168.5.251`).

### 3. Menjalankan Aplikasi Client GUI (Laptop 2 & Laptop 3)
```powershell
java -cp "target\classes;lib\jlayer-1.0.1.jar" Main
```
- **Laptop 2 (Livestreamer):** isi Username -> pilih `Livestreamer` -> isi IP Server -> **Connect** -> **Create Live** -> pilih **Music Mode** (`Browse Music` file `.mp3`/`.wav`) atau **Microphone Mode** -> **Start Live**.
- **Laptop 3 (Viewer):** isi Username -> pilih `Viewer` -> isi IP Server -> **Connect** -> pilih Live Room -> **Join Live** -> dengarkan audio & kirim komentar di **Live Chat**.

> **Catatan Windows Firewall:** Jika client dari laptop lain tidak bisa terhubung, pastikan semua laptop berada di Wi-Fi/LAN yang sama dan izinkan port TCP **5000** & **5001** (atau `java.exe`) di Windows Firewall laptop Server.

### 4. Menjalankan Pengujian Otomatis End-to-End
```powershell
java -cp "target\classes;lib\jlayer-1.0.1.jar" Main test localhost
java -cp "target\classes;lib\jlayer-1.0.1.jar" Main test 192.168.5.251
```

---

## Dokumentasi Implementasi 3 Materi Wajib

### 1. Socket Programming
- **Dual TCP Socket per Client (`SocketManager`, `MusicServer`, `MusicClient`):**
  - **Port 5000 (Control & Chat):** login, daftar room, create/join/leave room, track info, status siaran, dan live chat JSON.
  - **Port 5001 (Audio Streaming):** pengiriman dan distribusi chunk audio PCM secara terpisah agar audio tidak memblokir chat.
- **Custom Binary Protocol (`Packet`, `PacketType`, `PacketCodec`):**
  - Format frame: `[PACKET_TYPE (1 byte)][DATA_LENGTH (4 byte int)][PAYLOAD (N byte)]`.
  - Seluruh 16 tipe packet (`LOGIN`, `LOGIN_SUCCESS`, `LOGIN_FAILED`, `CREATE_ROOM`, `ROOM_CREATED`, `ROOM_LIST`, `JOIN_ROOM`, `JOIN_SUCCESS`, `LEAVE_ROOM`, `CHAT`, `AUDIO`, `TRACK_INFO`, `STREAM_START`, `STREAM_STOP`, `VIEWER_COUNT`, `ERROR`).
  - Pembacaan payload selalu menggunakan `DataInputStream.readFully(byte[])` agar tidak rusak bila TCP memecah paket.

### 2. Multithreading
- **Sisi Server (`MusicServer`, `ClientHandler`, `ClientManager`, `RoomManager`):**
  - `acceptorPool` (2 thread): menerima koneksi baru pada Port 5000 dan Port 5001.
  - `clientPool` (`ExecutorService`): satu thread `ClientHandler` independen untuk tiap client.
  - `chatPool` (`ExecutorService`): mem-broadcast pesan chat ke anggota room tanpa menghambat pembacaan socket.
  - `audioPool` (`ExecutorService`): menerima paket `AUDIO` dari Livestreamer dan meneruskannya ke seluruh Viewer di room terkait.
  - Koleksi thread-safe: `ConcurrentHashMap` pada `ClientManager`, `RoomManager`, dan `Room.viewers`.
- **Sisi Client (`MusicClient`, `ChatReceiver`, `AudioReceiver`, `AudioCapture`, `AudioPlayer`, `ui/*`):**
  - **UI Thread (Swing EDT):** seluruh pembaruan GUI dari thread jaringan dibungkus `SwingUtilities.invokeLater(...)`; proses `connectAndLogin` dijalankan di background thread agar GUI tidak freeze.
  - **ChatReceiver Thread:** membaca paket Control & Chat (Port 5000).
  - **AudioReceiver Thread:** membaca paket Audio (Port 5001) dan memasukkannya ke `AudioBuffer`.
  - **AudioPlayer Thread:** mengambil PCM dari `AudioBuffer` dan memutarnya ke `SourceDataLine`.
  - **AudioCapture Thread:** membaca file musik (WAV/MP3) atau `TargetDataLine` mic dan mengirim ke Port 5001.

### 3. Stream
- **Network Stream:** `Socket.getInputStream()` / `getOutputStream()` dibungkus `BufferedInputStream`/`BufferedOutputStream` dan `DataInputStream`/`DataOutputStream`.
- **Audio Stream (`FileAudioSource`, `MicrophoneSource`, `AudioPlayer`, `AudioBuffer`):**
  - Format internal seragam: **PCM 44.100 Hz, 16-bit, Stereo, `PCM_SIGNED`, Little Endian** (4096 byte/chunk ≈ 23 ms).
  - File **WAV** dibaca bertahap lewat `AudioInputStream` + konversi `AudioSystem.getAudioInputStream(PCM_FORMAT, raw)`.
  - File **MP3** di-decode per frame oleh **JLayer** (`Bitstream`, `Decoder`, `SampleBuffer`) menjadi PCM secara bertahap dengan real-time pacing (`176.400 byte/detik`) sehingga tidak mengirim seluruh file sekaligus.
  - **Microphone** dibaca bertahap via `TargetDataLine.read(...)` dan diputar pada Viewer via `SourceDataLine.write(...)` dengan `AudioBuffer` (`ArrayBlockingQueue` kapasitas 60 chunk, strategi *drop-oldest* saat overflow dan *pre-buffering* 4 chunk).

---

## Tabel Hasil Pengujian

| No | Skenario Pengujian | Hasil | Keterangan |
| :-: | :--- | :-: | :--- |
| 1 | Server berjalan & membuka Port 5000 & 5001 | **PASS** | Bind ke `0.0.0.0`, terakses via `localhost` & IP LAN `192.168.5.251` |
| 2 | 3 Client (1 Streamer + 2 Viewer) login bersamaan | **PASS** | Control Port 5000 & Audio Port 5001 tertaut untuk semua user |
| 3 | Livestreamer membuat Live Room (`CREATE_ROOM`) | **PASS** | `ROOM001` dibuat & daftar room terbroadcast ke semua client |
| 4 | Viewer melihat daftar room & bergabung (`JOIN_ROOM`) | **PASS** | Kedua Viewer masuk `ROOM001` & jumlah viewer ter-update |
| 5 | Livestreamer mengirim audio file WAV via Port 5001 | **PASS** | Kedua Viewer menerima chunk PCM bertahap secara real-time (`24` chunk/~550 ms) |
| 6 | Dukungan MP3 Decoder (JLayer) | **PASS** | `javazoom.jl.decoder.Decoder` termuat & terkompilasi di `FileAudioSource` |
| 7 | Dukungan Hardware Speaker & Microphone (`PCM_FORMAT`) | **PASS** | `SourceDataLine` (`true`) & `TargetDataLine` (`true`) terverifikasi di sistem |
| 8 | Live Chat dikirim bersamaan dengan audio streaming | **PASS** | Pesan JSON `CHAT` diterima Streamer & Viewer tanpa memutus aliran audio |
| 9 | Salah satu Viewer disconnect mendadak | **PASS** | Viewer-1 keluar bersih; Viewer-2 terus menerima chunk audio (`24 -> 42`) |
| 10 | Livestreamer menghentikan siaran (`STREAM_STOP`) | **PASS** | Viewer-2 menerima notifikasi berhenti |
| 11 | Penutupan aplikasi & shutdown server | **PASS** | Sisa client aktif `0`, semua socket & `ExecutorService` berhenti bersih |

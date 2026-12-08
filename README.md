# SafeWay — Smarter Routes, Safer Nights 🛡️

**SafeWay** adalah aplikasi Android navigasi dan keselamatan perjalanan malam berbasis komunitas yang dirancang khusus untuk mahasiswa kampus ITS Surabaya dan masyarakat sekitarnya. Aplikasi ini mengombinasikan peta interaktif, kalkulasi rute aman, pelaporan titik rawan komunitas, analisis kondisi jalan berbasis AI (*Google Gemini Vision*), serta sistem kontak darurat terpadu.

---

##  Fitur Utama

### 1.  Smart Safety Routing & Scoring
- **Opsi Rute Ganda**: Menghitung dua pilihan rute utama menggunakan OSRM (*Open Source Routing Machine*):
  1. **Rute Tercepat**: Jalur langsung dengan estimasi waktu terpendek.
  2. **Rute Via Pos Aman**: Jalur yang diprioritaskan melewati pos satpam, pos polisi, dan minimarket 24 jam.
- **Skor Keselamatan (*Safety Score*)**: Menghitung skor keamanan (0–100) berdasarkan jumlah titik rawan, penerangan jalan, dan keberadaan pos aman di sekitar rute.

### 2. Peta Interaktif & Pelaporan Komunitas (osmdroid + OpenStreetMap)
- **Penanda Pos Aman**: Menampilkan lokasi Pos Satpam 24 jam, Alfamart, Indomaret Point, dan Pos Polisi di sekitar ITS.
- **Titik Laporan Komunitas**: Menampilkan penanda laporan pengguna dengan 4 kategori utama:
  - **Gelap**: PJU Mati / Penerangan Redup
  - **Sepi**: Minim Aktivitas Kendaraan & Pejalan Kaki
  - **Rawan**: Area Waspada Kejahatan
  - **Jalan Rusak**: Aspal Berlubang / Retak
- **Keterangan Ringkas**: Tampilan legend 4 kategori dalam 1 baris horizontal yang hemat ruang di atas peta.

### 3. Pencarian Tujuan Otomatis (*Real-Time Autocomplete*)
- Pencarian alamat/tempat otomatis berbasis **Nominatim OpenStreetMap**.
- Menampilkan daftar saran lokasi (*autocomplete*) secara *real-time* saat pengguna mengetik (misalnya: *"Marina Emas Barat"*, *"Galaxy Mall"*, *"Keputih"*).

### 4. Pelaporan Titik Lokasi & Fitur Kelola
- **Pilih Titik di Peta**: Dukungan *long press* (ketuk tahan) pada titik mana saja di peta untuk memilih lokasi laporan secara presisi.
- **Penambahan Real-Time**: Laporan baru langsung muncul sebagai marker ikon di peta dan mengarahkan kamera ke lokasi tersebut.
- **Edit & Hapus Laporan**: Pengguna dapat memperbarui atau menghapus laporan melalui tab Feed Laporan.

### 5. SafeWay AI Assistant (Gemini 2.5 Flash)
- Asisten AI cerdas untuk bertanya kondisi rute malam, pos aman, dan saran perjalanan.
- **Format Teks Polos Rapi**: Balasan AI disajikan dalam format teks bersih tanpa tanda bintang (`**`/`***`) atau simbol markdown yang mengganggu.
- **Analisis Foto Jalan (*Gemini Vision*)**: Pengguna dapat mengambil foto kondisi jalan dan langsung dianalisis oleh AI mengenai tingkat penerangan dan keamanannya.

### 6. Kontak Darurat SOS (Multi-Contact & Liquid Glass Theme)
- Dialog pop-up bertema *Liquid Glass*.
- **Multi-Kontak**: Pengguna dapat menyimpan dan mengelola banyak nomor darurat (seperti Layanan 112, Pos Satpam ITS, atau keluarga).
- **Panggilan Langsung**: Fitur tombol panggil cepat ke nomor terdaftar tanpa warna merah yang mencolok.

### 7. Tampilan Adaptif & Mode Malam
- **Sensor Cahaya Ambient**: Otomatis berpindah ke mode malam (*Dark Mode*) saat penerangan sekitar redup (< 35 lux).
- **Kartu Cuaca 3D Glassmorphic**: Ilustrasi cuaca dengan efek awan transparan, matahari bersinar, dan tetesan hujan.
- **Bottom Navigation Bar**: Navigasi bawah berwarna putih bersih dengan indikator *liquid glass* hijau muda.
- **Sensor Kompas Integrasi**: Menyelaraskan orientasi peta dengan arah mata angin Utara (*CompassOverlay*).

---

## Workflow / Alur Penggunaan Aplikasi

```mermaid
flowchart TD
    A[Buka Aplikasi SafeWay] --> B[Welcome Screen: Smarter Routes, Safer Nights]
    B --> C[Masuk ke Beranda Utama]
    
    C --> D1[Cari Tujuan Pulang]
    C --> D2[Lapor Titik Jalan / Kamera AI]
    C --> D3[Tanya SafeWay AI]
    C --> D4[Akses Kontak SOS]
    
    D1 --> E1[Ketik Lokasi di Peta -> Pilih Saran Autocomplete]
    E1 --> E2[Lihat Pilihan Rute: Tercepat vs Via Pos Aman]
    E2 --> E3[Pilih Rute & Tekan Mulai Perjalanan Aman]
    
    D2 --> F1[Ambil Foto / Long Press Titik di Peta]
    F1 --> F2[Pilih Kategori: Gelap, Sepi, Rawan, Jalan Rusak]
    F2 --> F3[Marker Baru Ditambahkan Langsung di Peta]
    
    D3 --> G1[Tanya Rute / Kirim Foto ke Gemini AI]
    G1 --> G2[Terima Jawaban Teks Polos yang Rapi]
    
    D4 --> H1[Buka Pop-up SOS Liquid Glass]
    H1 --> H2[Panggil Nomor Darurat / Tambah Kontak Baru]
```

### Penjelasan Alur Kerja:
1. **Inisialisasi & Sapaan**: Pengguna disambut layar *Welcome* dan masuk ke Beranda yang menampilkan cuaca Surabaya, sensor cahaya, dan tombol cepat ke lokasi umum.
2. **Navigasi & Rute Aman**:
   - Pengguna memasukkan lokasi tujuan pada Tab Peta.
   - Sistem mencari lokasi via Nominatim Geocoding dan menampilkan opsi rute OSRM beserta *Safety Score*.
   - Saat perjalanan dimulai (*Mulai Perjalanan Aman*), sistem memantau jarak pengguna ke titik rawan secara berkala.
3. **Pelaporan Jalan**:
   - Pengguna dapat melapor via foto atau dengan *long press* di peta.
   - Laporan tersimpan di memori lokal (*SharedPreferences*) dan titik ikon langsung dirender di peta.
   - Pengguna dapat mengelola (edit/hapus) laporan pada Tab Laporan.
4. **Bantuan AI & Darurat**:
   - Konsultasi keselamatan kapan saja lewat Tab Tanya AI.
   - Tombol SOS tersedia di bagian atas peta dan profil untuk panggilan darurat cepat.

---

## Teknologi & Dependensi (Tech Stack)

| Komponen | Teknologi / Library |
| :--- | :--- |
| **Bahasa Pemrograman** | Kotlin |
| **Minimum SDK** | Android 7.0 (API Level 24) / Target SDK 35 |
| **Arsitektur UI** | Material Components, Custom Canvas 3D Graphics, Glassmorphism UI |
| **Peta & Pemetaan** | `org.osmdroid:osmdroid-android:6.1.20` & OpenStreetMap |
| **Routing & Geocoding** | OSRM (*Open Source Routing Machine*) & Nominatim API |
| **Artificial Intelligence** | Google Gemini 2.5 Flash API (Content Generation & Vision) |
| **Sensor & Hardware** | Ambient Light Sensor, GPS Location Provider, Hardware Camera, Internal Compass Provider |

---

## Cara Menjalankan Proyek (How to Run)

### 1. Prasyarat
- Android Studio Ladybug / Koala / ME (2024.1+)
- JDK 11 atau JDK 17
- Perangkat Android fisik atau Emulator (min API 24)

### 2. Kloning Repository
```bash
git clone https://github.com/username/SafeWay.git
cd SafeWay
```

### 3. Konfigurasi API Keys (`Secrets.kt`)
Buat file `Secrets.kt` di direktori `app/src/main/java/com/example/safeway/Secrets.kt` (dapat menyalin dari `Secrets.kt.example`):

```kotlin
package com.example.safeway

object Secrets {
    const val GEMINI_API_KEY = "YOUR_GEMINI_API_KEY_HERE"
    const val MAPTILER_KEY = "" // Opsional (jika menggunakan tile MapTiler)
}
```

### 4. Build & Run
Buka proyek di Android Studio, lalu jalankan perintah Gradle build atau tekan tombol **Run**:
```bash
./gradlew :app:assembleDebug
```

---

## Lisensi & Kredit
Dikembangkan untuk komunitas mahasiswa **ITS Surabaya**. Menggunakan tile peta dan data geografis dari **OpenStreetMap Contributors** serta layanan routing berbasis **OSRM**.

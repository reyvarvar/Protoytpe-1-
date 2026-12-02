# WhatWeDo

**Personal Workload & Feasibility Simulator**  
*Less Overthinking. Better Decisions.*

Aplikasi desktop untuk mahasiswa yang ingin melihat apakah agenda, tugas, dan target semester masih muat dalam waktu yang tersedia. WhatWeDo berjalan lokal dengan Java Swing. Untuk mencoba data semester Informatika, buka **Settings → Load Sample Semester**.

## Menggunakan aplikasi

- **Today** menampilkan sisa waktu produktif, agenda berlangsung, timeline, dan deadline. Gunakan **Can I Fit This?** untuk mencari sesi tambahan, atau **What If I Delay?** untuk membandingkan dampak penundaan. Preview Date menghitung dari awal tanggal pilihan.
- **Schedule** mengelola jadwal tetap dan pekerjaan fleksibel dengan pengulangan harian, mingguan, bulanan, atau sekali. **Auto Schedule** menampilkan usulan sesi untuk ditinjau sebelum diterapkan.
- **Simulator** menyediakan salinan profil untuk mengubah aktivitas, estimasi, kapasitas, atau mode minggu. Bandingkan hasilnya dengan minggu normal pada profil asli. **Apply Changes** menerapkan aktivitas dan kapasitas setelah konfirmasi.
- **Goals** mencatat jam yang sudah dikerjakan dan memeriksa kebutuhan target bersama tugas lain. **Insights** menampilkan distribusi beban, konflik, serta risiko deadline.
- **Settings** mengatur interval kerja dan mengelola profil. Ctrl+N membuka formulir aktivitas. Ctrl+S menyimpan profil lokal di `data/profil.wwd`. Export membuat salinan, Import memuatnya sebagai profil aktif.

## Asumsi perhitungan

Kapasitas awal 14 jam/hari berasal dari tiga interval produktif. Jeda di antaranya sudah dikeluarkan. Beban fleksibel menggunakan sisa estimasi × (1 + faktor ketidakpastian), ditambah 30% pada minggu sibuk. Gauge mengukur penggunaan waktu. Aktivitas yang bertabrakan tetap menyumbang beban masing-masing, sedangkan jam kalender yang ditempati dihitung sekali.

Analisis mengurutkan pekerjaan menurut deadline dan prioritas. Jam yang sudah dialokasikan ke satu pekerjaan mengurangi kapasitas untuk pekerjaan berikutnya. Periode analisis mencakup setidaknya tujuh hari dan diperpanjang sampai deadline terjauh pada profil. Untuk aktivitas fleksibel berulang, deadline pertama menentukan jarak deadline dari setiap kejadian. Perulangan diproyeksikan mulai tanggal analisis. Pengguna memperbarui progres sendiri.

## Menjalankan dan menguji

Gunakan **JDK 17 atau lebih baru** dengan dukungan desktop. Di direktori repo, jalankan perintah berikut di Windows CMD, PowerShell, atau terminal Linux.

```shell
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/whatwedo/Main.java tests/SimulationTest.java
java -ea -cp out SimulationTest
java -cp out whatwedo.Main
```

## Struktur

```text
src/whatwedo/
  Main.java
  model/     Activity, FixedSchedule, DynamicActivity, TargetGoal, Sample
  engine/    SimulationEngine
  storage/   ProfileStorage
  ui/        MainFrame, TodayPanel, SchedulePanel, SimulatorPanel,
             StressMeterPanel, ActivityEditor, Ui
tests/SimulationTest.java
data/        Profil lokal
```

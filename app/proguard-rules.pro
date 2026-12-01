# Aturan tambahan R8. Class dari manifest dan layout XML sudah dijaga otomatis oleh AGP,
# dan CameraX membawa aturannya sendiri.

# Nama class tidak diacak supaya laporan error dari pengguna tetap bisa dibaca.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

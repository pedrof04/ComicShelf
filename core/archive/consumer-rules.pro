# libarchive: métodos nativos e callbacks chamados a partir de JNI.
-keep class me.zhanghai.android.libarchive.** { *; }
# commons-compress referencia classes opcionais (xz, brotli, zstd, asm) que não usamos.
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn org.apache.commons.compress.harmony.**

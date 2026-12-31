# Entidades Room y contrato IPC de AiHub / Conector IA
-keep class dev.cpsaul.noticias.data.local.** { *; }
-keep class dev.cpsaul.conectoria.** { *; }

# Preservar líneas y ficheros para desofuscar informes de ErrorLog con retrace (§5.4)
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Evitar warnings de anotaciones opcionales de OkHttp / Jsoup
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
-dontwarn javax.annotation.**

# Voz natural: sherpa-onnx lee por JNI los campos de sus clases de configuración.
-keep class com.k2fsa.sherpa.onnx.** { *; }
# commons-compress: compresores opcionales que no se usan (solo bzip2 y tar).
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**
-dontwarn org.osgi.**
-dontwarn org.apache.commons.compress.harmony.**
-dontwarn org.apache.commons.lang3.**
-dontwarn org.apache.commons.io.**
-dontwarn org.apache.commons.codec.**

# Voces de Sapere: el motor de Rust busca estas clases y sus funciones por el nombre.
-keep class dev.cpsaul.noticias.learning.audio.NativeSpeech { *; }
-keep class dev.cpsaul.noticias.learning.audio.NativeSpeech$Sink { *; }

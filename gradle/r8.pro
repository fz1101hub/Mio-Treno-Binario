# Regole di R8 per Mio Treno (telefono e Wear OS). Le librerie portano già le loro.

# Il codice è aperto: niente nomi illeggibili, così una segnalazione di errore si legge senza altri file.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Ktor e OkHttp cercano da soli queste librerie, se ci sono: su Android non ci sono e non servono.
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**

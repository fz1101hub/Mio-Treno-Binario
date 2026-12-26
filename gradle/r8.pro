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

# WorkManager (lo usa Glance per i widget) crea da solo il suo archivio e i suoi lavori: le sue regole, scritte per R8 di prima,
# non dicono di tenere i costruttori, e senza l'app si chiude all'avvio. Trovato dal telefono virtuale.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class * implements androidx.startup.Initializer { <init>(); }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

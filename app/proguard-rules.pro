# FuelAuto ProGuard / R8 rules

# Keep Room entities & DAOs safely if accessed reflectively
-keep class it.fuelauto.app.data.local.** { *; }

# Keep domain models & Car App screen classes
-keep class it.fuelauto.app.model.** { *; }
-keep class it.fuelauto.app.car.** { *; }

# Silence harmless OkHttp/Conscrypt optional platform warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

-optimizationpasses 7
-allowaccessmodification
-mergeinterfacesaggressively
-flattenpackagehierarchy ''
-overloadaggressively
-renamesourcefileattribute ""
-ignorewarnings
-dontwarn **

# Unicode Homoglyph Obfuscation + Aggressive Identifier Obfuscation
-obfuscationdictionary dict.txt
-classobfuscationdictionary dict.txt
-packageobfuscationdictionary pkg_dict.txt

# Strip Kotlin Metadata, annotations, generics, parameter names & debug tables
-keepattributes Exceptions

# Strip Android logs, Java logging, OkHttp debug logs & Kotlin Intrinsics null-check English strings
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
-assumenosideeffects class java.util.logging.Logger {
    public void fine(...);
    public void finer(...);
    public void finest(...);
    public void info(...);
    public void warning(...);
    public void log(...);
}
-assumenosideeffects class okhttp3.internal.platform.Platform {
    public void log(...);
    public void logCloseableLeak(...);
}
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
}

# Strip OkHttp non-Android JVM platform shims
-assumevalues class okhttp3.internal.platform.BouncyCastlePlatform$Companion {
    public boolean isSupported() return false;
}
-assumevalues class okhttp3.internal.platform.ConscryptPlatform$Companion {
    public boolean isSupported() return false;
}
-assumevalues class okhttp3.internal.platform.OpenJSSEPlatform$Companion {
    public boolean isSupported() return false;
}
-assumevalues class okhttp3.internal.platform.Jdk8WithJettyBootPlatform$Companion {
    public okhttp3.internal.platform.Platform buildIfSupported() return null;
}

# JNI gateway registered via JNI_OnLoad -> RegisterNatives (com.teleport.so2.O0Il)
-keep class com.teleport.so2.O0Il {
    public static boolean isLoaded();
    public static native <methods>;
}

# Runtime trap classes kept active AND obfuscated into Unicode Homoglyph packages/identifiers
-keep,allowobfuscation class com.teleport.so2.p5.** { *; }
-keep,allowobfuscation class com.teleport.so2.p6.** { *; }
-keep,allowobfuscation class com.teleport.so2.p7.** { *; }
-keep,allowobfuscation class com.teleport.so2.p8.** { *; }

# 600 opaque build-generated decoy classes obfuscated into 40 Unicode Homoglyph folders
-keep,allowobfuscation class com.teleport.so2.d00.** { *; }
-keep,allowobfuscation class com.teleport.so2.d01.** { *; }
-keep,allowobfuscation class com.teleport.so2.d02.** { *; }
-keep,allowobfuscation class com.teleport.so2.d03.** { *; }
-keep,allowobfuscation class com.teleport.so2.d04.** { *; }
-keep,allowobfuscation class com.teleport.so2.d05.** { *; }
-keep,allowobfuscation class com.teleport.so2.d06.** { *; }
-keep,allowobfuscation class com.teleport.so2.d07.** { *; }
-keep,allowobfuscation class com.teleport.so2.d08.** { *; }
-keep,allowobfuscation class com.teleport.so2.d09.** { *; }
-keep,allowobfuscation class com.teleport.so2.d10.** { *; }
-keep,allowobfuscation class com.teleport.so2.d11.** { *; }
-keep,allowobfuscation class com.teleport.so2.d12.** { *; }
-keep,allowobfuscation class com.teleport.so2.d13.** { *; }
-keep,allowobfuscation class com.teleport.so2.d14.** { *; }
-keep,allowobfuscation class com.teleport.so2.d15.** { *; }
-keep,allowobfuscation class com.teleport.so2.d16.** { *; }
-keep,allowobfuscation class com.teleport.so2.d17.** { *; }
-keep,allowobfuscation class com.teleport.so2.d18.** { *; }
-keep,allowobfuscation class com.teleport.so2.d19.** { *; }
-keep,allowobfuscation class com.teleport.so2.d20.** { *; }
-keep,allowobfuscation class com.teleport.so2.d21.** { *; }
-keep,allowobfuscation class com.teleport.so2.d22.** { *; }
-keep,allowobfuscation class com.teleport.so2.d23.** { *; }
-keep,allowobfuscation class com.teleport.so2.d24.** { *; }
-keep,allowobfuscation class com.teleport.so2.d25.** { *; }
-keep,allowobfuscation class com.teleport.so2.d26.** { *; }
-keep,allowobfuscation class com.teleport.so2.d27.** { *; }
-keep,allowobfuscation class com.teleport.so2.d28.** { *; }
-keep,allowobfuscation class com.teleport.so2.d29.** { *; }
-keep,allowobfuscation class com.teleport.so2.d30.** { *; }
-keep,allowobfuscation class com.teleport.so2.d31.** { *; }
-keep,allowobfuscation class com.teleport.so2.d32.** { *; }
-keep,allowobfuscation class com.teleport.so2.d33.** { *; }
-keep,allowobfuscation class com.teleport.so2.d34.** { *; }
-keep,allowobfuscation class com.teleport.so2.d35.** { *; }
-keep,allowobfuscation class com.teleport.so2.d36.** { *; }
-keep,allowobfuscation class com.teleport.so2.d37.** { *; }
-keep,allowobfuscation class com.teleport.so2.d38.** { *; }
-keep,allowobfuscation class com.teleport.so2.d39.** { *; }

# Minimal Shizuku IPC contract (ShizukuProvider for Manifest + moe.shizuku AIDL; rest of rikka.shizuku obfuscated!)
-keep class rikka.shizuku.ShizukuProvider { *; }
-keep class moe.shizuku.** { *; }
# v373: ShizukuManager ищет rikka.shizuku.Shizuku.newProcess рефлексией по
# рантайм-декодированному имени — без keep R8 fullMode может вырезать/переименовать
# метод, и прямой exec-fallback тихо ломается
-keep class rikka.shizuku.Shizuku { *; }
# l0OI генерится из l0OI.aidl (binder-интерфейс UserService), l0IO — его имплементация
-keep class com.teleport.so2.l0OI { *; }
-keep class com.teleport.so2.l0OI$** { *; }
-keep class com.teleport.so2.l0IO { *; }
-keep class com.teleport.so2.l0IO$** { *; }

# JSON
-keep class org.json.** { *; }

# Preserve enum values()/valueOf() so R8 aggressive optimization never breaks Kotlin when-switch arrays
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

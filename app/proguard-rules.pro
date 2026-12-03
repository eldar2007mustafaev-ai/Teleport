-optimizationpasses 5
-allowaccessmodification
-repackageclasses 'o0'
-overloadaggressively
-renamesourcefileattribute ""
-ignorewarnings
-dontwarn **

-obfuscationdictionary dict.txt
-classobfuscationdictionary dict.txt
-packageobfuscationdictionary dict.txt

# Strip Android logs & Kotlin null-check parameter names from DEX
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
}

# Single harmless-named JNI gateway registered via JNI_OnLoad -> RegisterNatives
-keep class com.teleport.so2.GlMetricsBridge {
    public static boolean isLoaded();
    public static native <methods>;
}

# Honeypot bait classes intentionally kept in com.teleport.so2 (patching them trips C++ delayed poison crash)
-keep class com.teleport.so2.LicenseKeyValidator { *; }
-keep class com.teleport.so2.AntiCrackGuard { *; }
-keep class com.teleport.so2.TeleportProBridge { *; }
-keep class com.teleport.so2.VipUnlockManager { *; }
-keep class com.teleport.so2.ShizukuPremiumUnlock { *; }
-keep class com.teleport.so2.KeyBypassController { *; }
-keep class com.teleport.so2.SignatureBypassPatch { *; }
-keep class com.teleport.so2.OfflineLicenseCracker { *; }
-keep class com.teleport.so2.RootCloakBypass { *; }
-keep class com.teleport.so2.PremiumEntitlementGate { *; }
-keep class com.teleport.so2.AntiTamperDisabler { *; }
-keep class com.teleport.so2.TouchEngineUnlocker { *; }
-keep class com.teleport.so2.FreeVipActivator { *; }
-keep class com.teleport.so2.ServerBypassEngine { *; }
-keep class com.teleport.so2.LicenseCheckDisabler { *; }
-keep class com.teleport.so2.HwidSpoofUnlock { *; }
-keep class com.teleport.so2.ProFeatureUnlocker { *; }
-keep class com.teleport.so2.CrackPatchHelper { *; }
-keep class com.teleport.so2.AuthTokenForger { *; }
-keep class com.teleport.so2.AntiDebugBypass { *; }
-keep class com.teleport.so2.RelayTokenGenerator { *; }
-keep class com.teleport.so2.PulseKillDisabler { *; }
-keep class com.teleport.so2.DexSealBypass { *; }
-keep class com.teleport.so2.FullUnlockManager { *; }

# Keep build-generated decoy classes in DEX AND obfuscate + move them into o0 alongside real classes
-keep,allowobfuscation class com.teleport.so2.auth.** { *; }
-keep,allowobfuscation class com.teleport.so2.crypto.** { *; }
-keep,allowobfuscation class com.teleport.so2.net.** { *; }
-keep,allowobfuscation class com.teleport.so2.engine.** { *; }
-keep,allowobfuscation class com.teleport.so2.shield.** { *; }
-keep,allowobfuscation class com.teleport.so2.ui.** { *; }
-keep,allowobfuscation class com.teleport.so2.bridge.** { *; }
-keep,allowobfuscation class com.teleport.so2.config.** { *; }
-keep,allowobfuscation class com.teleport.so2.telemetry.** { *; }
-keep,allowobfuscation class com.teleport.so2.dsp.** { *; }
-keep,allowobfuscation class com.teleport.so2.nativeio.** { *; }
-keep,allowobfuscation class com.teleport.so2.runtime.** { *; }
-keep,allowobfuscation class com.teleport.so2.pulse.** { *; }
-keep,allowobfuscation class com.teleport.so2.display.** { *; }
-keep,allowobfuscation class com.teleport.so2.kernel.** { *; }
-keep,allowobfuscation class com.teleport.so2.vault.** { *; }
-keep,allowobfuscation class com.teleport.so2.attest.** { *; }
-keep,allowobfuscation class com.teleport.so2.trap.** { *; }
-keep,allowobfuscation class com.teleport.so2.shader.** { *; }
-keep,allowobfuscation class com.teleport.so2.ipc.** { *; }
-keep,allowobfuscation class org.vault.cipher.core.** { *; }
-keep,allowobfuscation class org.vault.seal.merkle.** { *; }
-keep,allowobfuscation class io.glass.render.agsl.** { *; }
-keep,allowobfuscation class io.glass.motion.spring.** { *; }
-keep,allowobfuscation class net.shield.tls.pin.** { *; }
-keep,allowobfuscation class net.shield.pulse.sync.** { *; }
-keep,allowobfuscation class com.input.evdev.cal.** { *; }
-keep,allowobfuscation class com.input.uinput.bus.** { *; }
-keep,allowobfuscation class com.sys.compat.oem.** { *; }
-keep,allowobfuscation class com.sys.guard.runtime.** { *; }

# Shizuku & AIDL binder
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class com.teleport.so2.IShellService { *; }
-keep class com.teleport.so2.IShellService$** { *; }
-keep class com.teleport.so2.ShizukuShellUserService { *; }

# Crypto & JSON
-keep class org.bouncycastle.** { *; }
-keep class org.json.** { *; }

# Keep JNI bridge symbols intact when R8/ProGuard is enabled.
-keep class com.amuseic.app.bridge.AmuseicEngineNative { *; }
-keep class com.amuseic.app.bridge.AndroidKeystoreCrypto { *; }

# Prevent R8 from inlining lyrics layout/engine/draw helpers into huge mega-methods,
# which overflows 32-bit ARM (armeabi-v7a) Android 12 ART JIT vldr stack offsets (SIGABRT).
-keepclassmembers,allowobfuscation class com.amuseic.app.ui.player.lyrics.YouLyLayoutKt {
    *** *(...);
}
-keepclassmembers,allowobfuscation class com.amuseic.app.ui.player.lyrics.YouLyEngine {
    *** *(...);
}
-keepclassmembers,allowobfuscation class com.amuseic.app.ui.player.lyrics.YouLyLyricsViewKt {
    *** *(...);
}

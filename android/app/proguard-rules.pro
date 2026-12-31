# Keep JNI bridge symbols intact when R8/ProGuard is enabled.
-keep class com.amuseic.app.bridge.AmuseicEngineNative { *; }

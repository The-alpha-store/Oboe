# DeckLab ProGuard / R8 Rules
# Preserves JNI native bindings (C++ Oboe audio engine), Room entities/DAOs,
# and OpenGL ES 3.0 renderer classes for release builds.

# Preserve source/line info for readable crash stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# ---- JNI / Native C++ Oboe Audio Engine ----
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.example.audio.NativeAudioEngine { *; }
-keep class com.example.audio.NativeAudioEngine$* { *; }
-keep class com.example.audio.AudioEngineInfo { *; }
-keep class com.example.audio.NativeDeckSnapshot { *; }
-keep class com.example.audio.MasterMeterSnapshot { *; }
-keep class com.example.audio.EnergyBandSnapshot { *; }
-keep class com.example.audio.RecordingTelemetry { *; }
-keep class com.example.audio.TrackAnalysisResult { *; }

# Keep Google Oboe classes if referenced via JNI/prefab
-keep class com.google.oboe.** { *; }

# ---- Room Database, Entities, DAOs, Migrations ----
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class com.example.data.** { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    public <init>();
}

# ---- OpenGL ES 3.0 Stage & Renderer ----
-keep class com.example.gl.** { *; }
-keep class * implements android.opengl.GLSurfaceView$Renderer { *; }

# ---- Keep Kotlin Metadata for reflection/Compose/Room safety ----
-keep class kotlin.Metadata { *; }

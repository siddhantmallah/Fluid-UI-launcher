# Everything Kite needs at runtime is referenced from the manifest or Kotlin code, so R8 keeps it automatically.

# ML Kit GenAI (Gemini Nano via AICore) talks to AICore over AIDL/protos that R8 can't see.
-keep class com.google.mlkit.genai.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_prompt.** { *; }
-keep class com.google.android.gms.internal.mlkit_genai_common.** { *; }
-keep class com.google.android.apps.aicore.** { *; }
-keep class com.google.ai.edge.aicore.** { *; }
-keep class com.google.mlkit.common.** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { *; }
-keep class com.google.firebase.components.** { *; }
-keep class com.google.android.gms.internal.mlkit_common.** { *; }

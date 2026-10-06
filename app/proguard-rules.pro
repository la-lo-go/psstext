# sherpa-onnx JNI reads Kotlin config objects by field name.
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class dev.lalogo.psstext.engine.WhistleNative { *; }
# ML Kit finds its components through manifest metadata and reflection. R8 must keep the registrars.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }

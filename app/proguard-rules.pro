# Keep sherpa-onnx JNI classes and native methods
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keepclassmembers class com.k2fsa.sherpa.onnx.** {
    native <methods>;
    *;
}

# Keep Room and Moshi models
-keep class com.example.data.** { *; }
-keep class com.example.voice.** { *; }
-keepattributes *Annotation*, Signature

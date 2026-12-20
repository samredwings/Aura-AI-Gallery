# Project-specific R8 rules.
# Add keep rules only when a library or reflection-based feature requires them.

# MediaPipe Tasks reflects over generated proto fields while constructing its task logger.
# Keep the generated metadata intact in minified debug and release builds.
-keep class com.google.mediapipe.proto.** { *; }
-keepclassmembers class com.google.mediapipe.proto.** { *; }

# Protobuf Lite uses reflection to discover GeneratedMessageLite default instances and fields.
# Keep generated messages intact so their static default-instance registration survives R8.
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }

# Room's generated schema and runtime metadata are read from annotated entities,
# DAOs and database definitions. Keep those declarations and their members stable.
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.Database class * { *; }

# Hilt discovers modules and injection points during component generation. The
# generated factories reference these constructors directly at runtime.
-keep @dagger.Module class * { *; }
-keep @dagger.hilt.InstallIn class * { *; }
-keepclasseswithmembers class * {
    @javax.inject.Inject <init>(...);
}

# Retain JNI declarations and names for the local LLM and ONNX runtimes.
-keepclasseswithmembernames class com.google.ai.edge.litertlm.** {
    native <methods>;
}
-keepclasseswithmembernames class ai.onnxruntime.** {
    native <methods>;
}

# ONNX Runtime's JNI resolves these wrapper classes by their original binary names.
# Their usage is partly invisible to R8 because FindClass is called from native code.
-keep class ai.onnxruntime.TensorInfo { *; }
-keep class ai.onnxruntime.OrtException { *; }
-keep class ai.onnxruntime.OnnxJavaType { *; }
-keep class ai.onnxruntime.NodeInfo { *; }
-keep class ai.onnxruntime.MapInfo { *; }
-keep class ai.onnxruntime.SequenceInfo { *; }
-keep class ai.onnxruntime.OnnxTensor { *; }
-keep class ai.onnxruntime.OnnxMap { *; }
-keep class ai.onnxruntime.OnnxSequence { *; }
-keep class ai.onnxruntime.OnnxSparseTensor { *; }
-keep class ai.onnxruntime.OnnxValue { *; }
-keep class ai.onnxruntime.OnnxModelMetadata { *; }
-keep class ai.onnxruntime.OrtSession { *; }

# MediaPipe task entry points cross native and Java APIs and are not all visible
# as ordinary application call sites to static analysis.
-keep class com.google.mediapipe.tasks.** { *; }

# Preserve preview methods for local IDE tooling. They remain unused in app flow.
-keepclasseswithmembers,allowoptimization class * {
    @androidx.compose.ui.tooling.preview.Preview <methods>;
}

-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations,AnnotationDefault,Signature

# NCNN JNI symbol names must remain stable in minified release builds.
-keep class ai.sakana.aura.gallery.data.vision.ncnn.NcnnNativeBridge { *; }

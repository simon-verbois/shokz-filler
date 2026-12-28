# Loaded by reflection or from native code.
-keep class com.yausername.** { *; }
-keep class com.k2fsa.sherpa.onnx.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keep class org.apache.commons.compress.** { *; }
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod
-dontwarn org.apache.commons.compress.**
-dontwarn com.fasterxml.jackson.**
-dontobfuscate

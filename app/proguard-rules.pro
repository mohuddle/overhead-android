# Keep line numbers for crash traces without leaking original source paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Gson: TypeToken and generic metadata under R8 full mode.
-keepattributes Signature,EnclosingMethod,InnerClasses
-keepattributes *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken { <init>(); }

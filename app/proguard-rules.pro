# Keep line numbers for crash traces without leaking original source paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Gson: TypeToken and reflective field access for alerted map persistence.
-keepattributes Signature
-keepattributes *Annotation*
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

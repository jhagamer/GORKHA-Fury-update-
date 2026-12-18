# JNI entry points are looked up by name
-keep class com.gurkhafury.app.core.Core { *; }
-keepclasseswithmembernames class * { native <methods>; }

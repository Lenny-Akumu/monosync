-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ua.monosync.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class ua.monosync.**$$serializer { *; }
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn java.beans.**
-dontwarn java.lang.management.**
-dontwarn java.lang.reflect.Annotated*
-dontwarn javax.**
-dontwarn org.slf4j.**
-dontwarn com.google.auto.value.**
-dontwarn io.opentelemetry.**
-dontwarn io.swagger.**
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
-keep class com.google.ai.edge.litertlm.** { *; }
-dontwarn com.google.ai.edge.litertlm.**
-dontwarn org.tensorflow.lite.**

-keep class com.example.data.** { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <init>(...);
    @androidx.annotation.Keep *;
}
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

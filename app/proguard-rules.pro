-keep class com.example.data.** { *; }
-keep class com.example.bridge.** { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep <init>(...);
    @androidx.annotation.Keep *;
}
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**

-keep class okhttp3.** { *; }
-keep interface okhttp3.** { *; }

-keep class com.google.firebase.** { *; }
-keep class com.google.android.gms.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-keep class androidx.credentials.** { *; }

-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

-keepnames class androidx.navigation.** { *; }
-keep class coil.** { *; }

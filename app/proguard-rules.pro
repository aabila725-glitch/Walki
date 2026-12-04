# WalkieNet ProGuard / R8 Keep Rules

-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Keep @Keep annotated classes and members (e.g. Firestore UserAccount)
-keep class androidx.annotation.Keep
-keep @androidx.annotation.Keep class * {
    <init>(...);
    *;
}
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# Keep Firestore data models and Owner verification config
-keep class com.example.data.** { *; }
-keepclassmembers class com.example.data.** { *; }
-keep class com.example.auth.OwnerConfig { *; }

# Keep Firebase Firestore & Google Credential Manager annotations
-keepattributes SourceFile,LineNumberTable
-dontwarn org.slf4j.**

# Add project specific ProGuard rules here.

# Preserve line numbers for easier stack traces
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# Keep Gson model classes annotated with @SerializedName (prevents reflection issues)
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}

# Keep Retrofit 2 classes and interfaces
-keep class retrofit2.** { *; }
-keepclasseswithmembers class * {
    @retrofit2.http.* <methods>;
}
-dontwarn retrofit2.**

# Keep OkHttp 3 classes
-keep class okhttp3.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep Gson classes
-keep class com.google.gson.** { *; }

# Keep OnCab App Network, Auth, Models and UI
-keep class com.oncab.driver.Network.** { *; }
-keep interface com.oncab.driver.Network.** { *; }
-keep class com.oncab.driver.Auth.** { *; }
-keep class com.oncab.driver.Model.** { *; }
-keep class com.oncab.driver.ui.** { *; }

# Keep WorkManager
-keep class androidx.work.** { *; }

# Keep Firebase
-keep class com.google.firebase.** { *; }

# Keep common entry points (Activities, Services, BroadcastReceivers, ContentProviders)
-keep public class * extends android.app.Activity
-keep public class * extends android.app.Service
-keep public class * extends android.content.BroadcastReceiver
-keep public class * extends android.content.ContentProvider

# Keep enums
-keepclassmembers enum * { *; }

# Keep annotations
-keep @interface * { *; }

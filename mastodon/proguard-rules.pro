-keep public class org.joinmastodon.android.model.**{
	<fields>;
}

-keepclassmembers class org.joinmastodon.android.api.**$*{
	*;
}

-keep class org.joinmastodon.android.** { *; }

-dontwarn android.app.BroadcastOptions
-dontwarn android.window.OnBackAnimationCallback
-dontwarn android.window.BackEvent

-keepnames public enum * {
	*;
}

-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
  @com.squareup.otto.Subscribe <methods>;
}

-keepattributes LineNumberTable

-keepattributes *
-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

-keep class org.joinmastodon.android.** { *; }

-keep interface org.parceler.Parcel
-keep @org.parceler.Parcel class * { *; }
-keep class **$$Parcelable { *; }

-keepattributes Signature

-keepattributes *Annotation*

-dontwarn sun.misc.**

-keep class com.google.gson.examples.android.model.** { <fields>; }

-keep class * extends com.google.gson.TypeAdapter
-keep class * implements com.google.gson.TypeAdapterFactory
-keep class * implements com.google.gson.JsonSerializer
-keep class * implements com.google.gson.JsonDeserializer

-keepclassmembers,allowobfuscation class * {
  @com.google.gson.annotations.SerializedName <fields>;
}

-keep,allowobfuscation,allowshrinking class com.google.gson.reflect.TypeToken
-keep,allowobfuscation,allowshrinking class * extends com.google.gson.reflect.TypeToken

# Rahelkadon custom views, theme palette enum, and global preferences
-keep class org.joinmastodon.android.ui.views.ThemeSwatchView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class org.joinmastodon.android.api.session.AccountLocalPreferences$ColorPreference {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    *;
}
-keep class org.joinmastodon.android.GlobalUserPreferences {
    public static <fields>;
}

-dontobfuscate

# Preserve Predictive Back callbacks in appkit 1.5.3
-keep class * implements android.window.OnBackAnimationCallback { *; }
-keep class * implements android.window.OnBackInvokedCallback { *; }
-keep class me.grishka.appkit.FragmentStackActivity$* { *; }
-keep class me.grishka.appkit.views.BottomSheet$* { *; }

# App Data Blocker ProGuard / R8 Rules
# Works with proguard-android-optimize.txt (R8 full optimization & obfuscation)

# Preserve AndroidViewModel constructor invoked reflectively by ViewModelProvider
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}

# Preserve stack trace line numbers for Play Console deobfuscation while hiding source file names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

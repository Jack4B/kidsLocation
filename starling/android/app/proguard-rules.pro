# Unused library code goes, names stay: a crash report must be readable, and
# the size comes from the code that is cut, not from shorter names.
-dontobfuscate

# The page calls these by name.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

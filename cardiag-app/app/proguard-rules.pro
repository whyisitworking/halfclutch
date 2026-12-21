# Phonon is called through JNA, which finds its classes by name (xn-ptts/android/README.md)
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn java.awt.**

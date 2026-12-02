# Frequency release rules. Libraries in use ship their own consumer rules
# (Compose, Room, DataStore, kotlinx.serialization), so this file stays small.

# Keep line numbers for readable crash reports, but hide the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# NewPipe Extractor (stream fallback) runs YouTube's player code with Rhino, which uses
# reflection. Keep both, and ignore desktop-only classes they reference.
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.tools.**
-dontwarn javax.script.**
-dontwarn java.beans.**
-dontwarn jdk.dynalink.**
-dontwarn com.google.re2j.**

# Material icons: some icons (Search, Library) didn't draw in the optimised build. Let R8 drop
# the icons we don't use, but leave the ones we use as they are instead of rewriting them.
-keep,allowshrinking class androidx.compose.material.icons.** { *; }

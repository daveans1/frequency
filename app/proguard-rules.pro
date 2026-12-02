# Frequency release rules. Libraries in use ship their own consumer rules
# (Compose, Room, DataStore, kotlinx.serialization), so this file stays small.

# Keep line numbers for readable crash reports, but hide the source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

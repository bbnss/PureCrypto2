# PureCrypto2 R8 rules.
# Libraries in use (kotlinx.serialization, OkHttp, Room, WorkManager, Glance, Coil, Navigation)
# ship their own consumer rules, so only project-specific rules belong here.

# Keep line numbers so crash reports from users stay readable, but hide source file names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

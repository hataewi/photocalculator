# R8 keeps the attributes Compose and CameraX rely on at runtime.
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, MethodParameters

# CameraX ships consumer rules for its own classes; nothing extra is needed here.
# The app itself uses no reflection, so the default rules cover the rest.

# Keep crash reports readable in the stack traces the system collects.
-keepattributes SourceFile, LineNumberTable
-renamesourcefileattribute SourceFile

# No reflection-based serialization is used (org.json by hand), so defaults are enough.

# Debug logs (More → Debug logs) show where a failure happened. Keep TorchKeep's own class and
# method names and line numbers readable there; the source is public, so this hides nothing.
-keepattributes SourceFile,LineNumberTable
-keepnames class com.captaintorch.vault.** { *; }

# Kuromoji loads its dictionary files by class and package name, so R8 must not rename them.
-keep class com.atilika.kuromoji.** { *; }

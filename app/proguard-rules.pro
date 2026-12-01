# AI Tavern World ProGuard Rules
-keepattributes *Annotation*
-keepattributes SourceFile,LineNumberTable
-keepclassmembers class * extends androidx.room.RoomDatabase { *; }
-keep class com.aitavern.world.data.entity.** { *; }

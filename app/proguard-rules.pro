# Glance and WorkManager create these by reflection. R8 full mode drops no-arg constructors
# from bare "-keep class" library rules, which left widgets loading forever and their buttons dead.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }
-keep class * extends androidx.work.InputMerger { public <init>(); }
-keep class * extends androidx.work.ListenableWorker { public <init>(android.content.Context, androidx.work.WorkerParameters); }
-keep class androidx.work.impl.WorkDatabase_Impl { public <init>(); }
# Glance remembers widgets by class name; renaming between versions loses them on update.
-keepnames class * extends androidx.glance.appwidget.GlanceAppWidget

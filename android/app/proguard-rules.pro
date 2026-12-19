# Existing installations have WorkManager rows keyed by the original class names.
-keep class com.anonymous.** extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keepnames class com.anonymous.flick.data.FlickDatabase
-keep class com.anonymous.flick.data.FlickDatabase_Impl { public <init>(); }

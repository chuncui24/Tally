# ---------------------------------------------------------------------------
# Gson：BackupData 与 AA 同步 payload 通过反射读写字段，保留字段名避免 JSON 不兼容。
# ---------------------------------------------------------------------------
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses,EnclosingMethod

-keep class com.example.budgetapp.BackupData { *; }
-keep class com.example.budgetapp.BackupData$* { *; }
-keepclassmembers class com.example.budgetapp.database.** { <fields>; }
-keep class com.example.budgetapp.aa.AaSyncEngine$* { *; }
-keep class com.example.budgetapp.util.ExternalImportHelper$ExternalRecord { *; }

# ---------------------------------------------------------------------------
# LSPosed / Xposed 入口由 assets/xposed_init 与运行时代码按类名加载。
# ---------------------------------------------------------------------------
-keep class com.example.budgetapp.xposed.** { *; }
-keep class com.example.budgetapp.xiaoai.XiaoAiHookConfig { *; }
-keep class com.example.budgetapp.xiaoai.XiaoAiBillReceiver { *; }

# ---------------------------------------------------------------------------
# Shizuku：通过反射调用隐藏 API。
# ---------------------------------------------------------------------------
-keep class rikka.shizuku.** { *; }

# ---------------------------------------------------------------------------
# ONNX Runtime：JNI 导出符号与 Java 类名绑定，不能混淆。
# ---------------------------------------------------------------------------
-keep class ai.onnxruntime.** { *; }

# ---------------------------------------------------------------------------
# 按需下载组件：管理器入口、OCR/原生管线与 JNI 方法名必须保留。
# ---------------------------------------------------------------------------
-keep class com.example.budgetapp.pack.** { *; }
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.libraries.vision.visionkit.pipeline.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}

# ---------------------------------------------------------------------------
# Room / WorkManager：Room 通过反射调用生成的 *_Impl 无参构造器，
# 保留所有 RoomDatabase 子类的类名与构造器（含 WorkDatabase_Impl、AppDatabase_Impl）。
# ---------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# WorkManager 通过反射按类名创建 Worker，保留两个应用 Worker 的类名与构造器。
-keep class com.example.budgetapp.service.AccessibilityGuardWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }
-keep class com.example.budgetapp.service.RecurringTransactionWorker { <init>(android.content.Context, androidx.work.WorkerParameters); *; }

# ---------------------------------------------------------------------------
# Apache POI / XMLBeans：WorkbookFactory 使用 ServiceLoader，XMLBeans 通过反射
# 加载生成的 OpenXML schema 与 TypeSystemHolder。
# ---------------------------------------------------------------------------
-keep class org.apache.poi.ss.usermodel.WorkbookProvider { *; }
-keep class * implements org.apache.poi.ss.usermodel.WorkbookProvider { *; }
-keep class org.apache.poi.xssf.usermodel.XSSFWorkbookFactory { *; }
-keep class org.apache.poi.hssf.usermodel.HSSFWorkbookFactory { *; }
-keep class org.apache.poi.schemas.** { *; }
-keep class org.apache.xmlbeans.** { *; }
-keep class org.openxmlformats.** { *; }
-keep class schemaorg_apache_xmlbeans.** { *; }

-dontwarn org.apache.poi.**
-dontwarn org.apache.xmlbeans.**
-dontwarn org.openxmlformats.**
-dontwarn org.apache.commons.**
-dontwarn org.apache.logging.log4j.**
-dontwarn org.slf4j.**
-dontwarn com.graphbuilder.**
-dontwarn org.osgi.**
-dontwarn javax.**
-dontwarn java.awt.**
-dontwarn com.zaxxer.sparsebits.**
-dontwarn org.brotli.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.junit.**

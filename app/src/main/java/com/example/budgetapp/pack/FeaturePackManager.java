package com.example.budgetapp.pack;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

import com.example.budgetapp.BuildConfig;
import com.example.budgetapp.R;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 大体积识别组件的按需下载管理器（纯自建下载，不依赖 Google Play 服务）。
 *
 * 组件包下载/导入到应用私有目录 {@code filesDir/feature_packs/<id>/}，
 * 先校验整个 zip 的 SHA-256，再逐文件校验，通过后原子切换目录并写入就绪标记。
 * 侧载/无 Play 服务场景可直接导入下载好的离线 zip。
 */
public final class FeaturePackManager {

    private static final String TAG = "FeaturePackManager";
    private static final String PACK_ROOT = "feature_packs";
    private static final String READY_MARKER = ".ready";
    private static final String NOTIFY_CHANNEL = "feature_pack_download";
    private static final int MAX_DOWNLOAD_BYTES = 128 * 1024 * 1024;

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(2);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<Pack, PackStatus> STATUS = new ConcurrentHashMap<>();
    private static final Map<Pack, Boolean> VERIFIED = new ConcurrentHashMap<>();
    private static final Map<Pack, Long> LAST_BACKGROUND_ATTEMPT = new ConcurrentHashMap<>();
    private static boolean vectorNativeLoaded = false;
    private static boolean ocrNativeLoaded = false;

    private FeaturePackManager() {
    }

    public static final class PackFile {
        public final String path;
        public final long size;
        public final String sha256;

        PackFile(String path, long size, String sha256) {
            this.path = path;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    public enum Pack {
        VECTOR(
                "vector",
                "向量模型组件",
                "bge-small-zh + ONNX Runtime，用于离线语义分类与向量学习",
                "vector-pack-v1.zip",
                22_841_906L,
                "81a746d1091be95703fe39a6ad4743a123bc803f1d3888c99bf4879f7b2e7608",
                1,
                new PackFile[]{
                        new PackFile("lib/arm64-v8a/libonnxruntime.so", 18_214_224L,
                                "999ecfdb5b5a13e4097487773b6d71ce8a075408a237daab072e8f5e817bd78e"),
                        new PackFile("lib/arm64-v8a/libonnxruntime4j_jni.so", 100_600L,
                                "5614bd018cca9031c4dbcfc2a3bece42fae52861a92ff09c4bd2491bd93ac758"),
                        new PackFile("models/bge-small-zh-v1.5-int8.onnx", 24_010_842L,
                                "15b717c382bcb518ba457b93ea6850ede7f4f1cd8937454aa06972366cd19bcc")
                }
        ),
        OCR(
                "ocr",
                "OCR 识别组件",
                "MLKit 中文 OCR 原生引擎，用于截图账单和自动记账图片识别",
                "ocr-pack-v1.zip",
                4_395_483L,
                "400968281a01d1385829db23d46131684040f0ad0cf0c642230a6d0070e495bf",
                1,
                new PackFile[]{
                        new PackFile("lib/arm64-v8a/libmlkit_google_ocr_pipeline.so", 11_064_544L,
                                "fa41d509a661e8aa8b3e3ac1a28541f8823f308414fcad733fe26d61feea2646")
                }
        );

        public final String id;
        public final String displayName;
        public final String description;
        public final String fileName;
        public final long zipSize;
        public final String zipSha256;
        public final int version;
        public final PackFile[] files;

        Pack(String id, String displayName, String description, String fileName,
             long zipSize, String zipSha256, int version, PackFile[] files) {
            this.id = id;
            this.displayName = displayName;
            this.description = description;
            this.fileName = fileName;
            this.zipSize = zipSize;
            this.zipSha256 = zipSha256;
            this.version = version;
            this.files = files;
        }

        public String approximateSize() {
            return String.format(java.util.Locale.CHINA, "%.1f MB", zipSize / 1000000.0);
        }
    }

    public static final class PackStatus {
        public enum State {
            NOT_DOWNLOADED,
            DOWNLOADING,
            VERIFYING,
            READY,
            OFFLINE,
            ERROR
        }

        public final State state;
        public final int progress;
        public final String message;

        PackStatus(State state, int progress, String message) {
            this.state = state;
            this.progress = progress;
            this.message = message;
        }

        public boolean isBusy() {
            return state == State.DOWNLOADING || state == State.VERIFYING;
        }

        public boolean isReady() {
            return state == State.READY;
        }
    }

    public static final class PackNotReadyException extends Exception {
        public PackNotReadyException(String message) {
            super(message);
        }
    }

    public interface Listener {
        void onFinished(boolean success, PackStatus status);
    }

    public static PackStatus getStatus(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        PackStatus current = STATUS.get(pack);
        if (current != null) {
            if (current.state == PackStatus.State.READY) {
                return current;
            }
            if (current.state != PackStatus.State.NOT_DOWNLOADED) {
                return current;
            }
        }
        if (isInstalled(app, pack)) {
            PackStatus ready = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
            STATUS.put(pack, ready);
            return ready;
        }
        return new PackStatus(
                PackStatus.State.NOT_DOWNLOADED,
                0,
                "未下载（约 " + pack.approximateSize() + "）"
        );
    }

    public static boolean isInstalled(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        Boolean cached = VERIFIED.get(pack);
        if (Boolean.TRUE.equals(cached)) return true;
        synchronized (pack) {
            if (Boolean.TRUE.equals(VERIFIED.get(pack))) return true;
            boolean ok = verifyInstalledFiles(app, pack);
            if (ok) VERIFIED.put(pack, true);
            return ok;
        }
    }

    public static File getPackDir(Context context, Pack pack) {
        return new File(new File(context.getApplicationContext().getFilesDir(), PACK_ROOT), pack.id);
    }

    public static File vectorModelFile(Context context) {
        return new File(getPackDir(context, Pack.VECTOR), "models/bge-small-zh-v1.5-int8.onnx");
    }

    /** 向量推理前调用：校验私有目录产物并预加载真实 JNI 库。 */
    public static synchronized void requireVectorRuntime(Context context) throws PackNotReadyException {
        Context app = context.getApplicationContext();
        if (!isInstalled(app, Pack.VECTOR)) {
            throw new PackNotReadyException("向量模型组件未下载或完整性校验失败，请前往下载或导入离线功能包");
        }
        if (vectorNativeLoaded) return;
        File dir = getPackDir(app, Pack.VECTOR);
        File core = new File(dir, "lib/arm64-v8a/libonnxruntime.so");
        File jni = new File(dir, "lib/arm64-v8a/libonnxruntime4j_jni.so");
        try {
            ensureExecutable(core);
            ensureExecutable(jni);
            System.load(core.getAbsolutePath());
            System.load(jni.getAbsolutePath());
            vectorNativeLoaded = true;
        } catch (Throwable t) {
            throw new PackNotReadyException("向量模型组件加载失败：" + safeMessage(t));
        }
    }

    /** OCR 推理前调用：校验私有目录产物并预加载真实 MLKit 原生库。 */
    public static synchronized void requireOcrRuntime(Context context) throws PackNotReadyException {
        Context app = context.getApplicationContext();
        if (!isInstalled(app, Pack.OCR)) {
            throw new PackNotReadyException("OCR 识别组件未下载或完整性校验失败，请前往下载或导入离线功能包");
        }
        if (ocrNativeLoaded) return;
        File lib = new File(getPackDir(app, Pack.OCR),
                "lib/arm64-v8a/libmlkit_google_ocr_pipeline.so");
        try {
            ensureExecutable(lib);
            System.load(lib.getAbsolutePath());
            ocrNativeLoaded = true;
        } catch (Throwable t) {
            throw new PackNotReadyException("OCR 识别组件加载失败：" + safeMessage(t));
        }
    }

    /** 在线下载（已安装则直接返回 READY，不重复下载）。 */
    public static void startDownload(Context context, Pack pack, Listener listener) {
        Context app = context.getApplicationContext();
        if (isInstalled(app, pack)) {
            PackStatus ready = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
            STATUS.put(pack, ready);
            if (listener != null) MAIN.post(() -> listener.onFinished(true, ready));
            return;
        }
        PackStatus current = STATUS.get(pack);
        if (current != null && current.isBusy()) {
            if (listener != null) MAIN.post(() -> listener.onFinished(false, current));
            return;
        }
        String base = BuildConfig.FEATURE_PACK_BASE_URL == null
                ? "" : BuildConfig.FEATURE_PACK_BASE_URL.trim();
        if (TextUtils.isEmpty(base)) {
            PackStatus error = new PackStatus(PackStatus.State.ERROR, 0,
                    "未配置下载源，请导入已下载的离线功能包");
            STATUS.put(pack, error);
            if (listener != null) MAIN.post(() -> listener.onFinished(false, error));
            return;
        }
        final String url = base + "/" + pack.fileName;
        PackStatus start = new PackStatus(PackStatus.State.DOWNLOADING, 0, "准备下载…");
        STATUS.put(pack, start);
        EXEC.execute(() -> {
            PackStatus result;
            try {
                File tmp = new File(packRoot(app), "." + pack.id + ".download.tmp");
                downloadToFile(url, tmp, pack);
                STATUS.put(pack, new PackStatus(PackStatus.State.VERIFYING, 100, "正在校验完整性…"));
                installFromZip(app, pack, tmp);
                result = new PackStatus(PackStatus.State.READY, 100, "已下载并通过完整性校验");
                VERIFIED.put(pack, true);
            } catch (Exception e) {
                if (isNetworkFailure(e)) {
                    result = new PackStatus(PackStatus.State.OFFLINE, 0,
                            "当前无网络或无法连接下载服务器，请检查网络后重试，或导入离线功能包");
                } else {
                    result = new PackStatus(PackStatus.State.ERROR, 0,
                            "下载失败：" + safeMessage(e));
                }
            }
            STATUS.put(pack, result);
            notifyResult(app, pack, result);
            if (listener != null) {
                final PackStatus delivered = result;
                MAIN.post(() -> listener.onFinished(delivered.isReady(), delivered));
            }
        });
    }

    /** 通过系统文件选择器导入离线 zip（侧载/无 Play 服务降级路径）。 */
    public static void importFromUri(Context context, Pack pack, Uri uri, Listener listener) {
        Context app = context.getApplicationContext();
        PackStatus current = STATUS.get(pack);
        if (current != null && current.isBusy()) {
            if (listener != null) MAIN.post(() -> listener.onFinished(false, current));
            return;
        }
        PackStatus start = new PackStatus(PackStatus.State.VERIFYING, 0, "正在读取并校验离线包…");
        STATUS.put(pack, start);
        EXEC.execute(() -> {
            PackStatus result;
            try {
                File tmp = new File(packRoot(app), "." + pack.id + ".import.tmp");
                copyUriToFile(app, uri, tmp);
                installFromZip(app, pack, tmp);
                result = new PackStatus(PackStatus.State.READY, 100, "已导入并通过完整性校验");
                VERIFIED.put(pack, true);
            } catch (Exception e) {
                result = new PackStatus(PackStatus.State.ERROR, 0,
                        "导入失败：" + safeMessage(e));
            }
            STATUS.put(pack, result);
            notifyResult(app, pack, result);
            if (listener != null) {
                final PackStatus delivered = result;
                MAIN.post(() -> listener.onFinished(delivered.isReady(), delivered));
            }
        });
    }

    /**
     * 后台/无界面场景触发：尝试下载，发送状态通知；离线或失败时给出可读提示。
     */
    public static void requestBackgroundPack(Context context, Pack pack) {
        Context app = context.getApplicationContext();
        if (isInstalled(app, pack)) return;
        PackStatus status = getStatus(app, pack);
        if (!status.isBusy()) {
            long now = SystemClock.elapsedRealtime();
            Long last = LAST_BACKGROUND_ATTEMPT.get(pack);
            if (last == null || now - last >= 60_000L) {
                LAST_BACKGROUND_ATTEMPT.put(pack, now);
                startDownload(app, pack, (success, result) -> notifyResult(app, pack, result));
            }
        }
        PackStatus afterStart = getStatus(app, pack);
        notifyResult(app, pack, afterStart);
    }

    private static File packRoot(Context app) {
        File root = new File(app.getFilesDir(), PACK_ROOT);
        if (!root.exists()) root.mkdirs();
        return root;
    }

    private static boolean verifyInstalledFiles(Context app, Pack pack) {
        File dir = getPackDir(app, pack);
        File marker = new File(dir, READY_MARKER);
        if (!marker.isFile()) return false;
        try {
            String expected = pack.version + "|" + pack.zipSha256;
            String actual = new String(readAllBytes(marker), StandardCharsets.UTF_8).trim();
            if (!expected.equals(actual)) return false;
            for (PackFile spec : pack.files) {
                File f = new File(dir, spec.path);
                if (!f.isFile() || f.length() != spec.size) return false;
                if (!spec.sha256.equalsIgnoreCase(sha256(f))) return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void downloadToFile(String urlText, File tmp, Pack pack) throws IOException {
        File parent = tmp.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlText).openConnection();
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(30_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Tally-FeaturePack/1");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("服务器返回 HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            if (total > 0 && total != pack.zipSize) {
                throw new IOException("下载包大小不符（实际 " + total + "，预期 " + pack.zipSize + "）");
            }
            long copied = 0;
            byte[] buf = new byte[64 * 1024];
            long lastReported = 0L;
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
                int n;
                while ((n = in.read(buf)) > 0) {
                    copied += n;
                    if (copied > MAX_DOWNLOAD_BYTES) {
                        throw new IOException("下载包超过安全大小限制");
                    }
                    out.write(buf, 0, n);
                    if (total > 0 && copied - lastReported >= 256 * 1024) {
                        lastReported = copied;
                        int percent = (int) Math.min(99, copied * 100 / total);
                        STATUS.put(pack, new PackStatus(
                                PackStatus.State.DOWNLOADING, percent, "正在下载 " + percent + "%…"));
                    }
                }
                out.flush();
            }
            if (tmp.length() != pack.zipSize) {
                throw new IOException("下载包大小校验失败（实际 " + tmp.length()
                        + "，预期 " + pack.zipSize + "）");
            }
        } catch (IOException e) {
            if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            throw e;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void copyUriToFile(Context app, Uri uri, File tmp) throws IOException {
        File parent = tmp.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        try (InputStream in = app.getContentResolver().openInputStream(uri);
             OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            if (in == null) throw new IOException("无法打开所选文件");
            byte[] buf = new byte[64 * 1024];
            long copied = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                copied += n;
                if (copied > MAX_DOWNLOAD_BYTES) {
                    throw new IOException("所选文件超过安全大小限制");
                }
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (IOException e) {
            if (tmp.exists()) //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            throw e;
        }
    }

    private static void installFromZip(Context app, Pack pack, File zipFile) throws IOException {
        try {
            if (zipFile.length() != pack.zipSize) {
                throw new IOException("安装包大小校验失败（实际 " + zipFile.length()
                        + "，预期 " + pack.zipSize + "）");
            }
            String actualZipSha = sha256(zipFile);
            if (!pack.zipSha256.equalsIgnoreCase(actualZipSha)) {
                throw new IOException("安装包 SHA-256 校验失败，文件可能损坏或与当前版本不匹配");
            }
            File root = packRoot(app);
            File staging = new File(root, "." + pack.id + ".staging");
            deleteRecursively(staging);
            if (!staging.mkdirs()) throw new IOException("无法创建组件解压目录");

            Map<String, PackFile> expected = new HashMap<>();
            for (PackFile f : pack.files) expected.put(f.path, f);
            int extracted = 0;
            try (ZipInputStream zis = new ZipInputStream(
                    new BufferedInputStream(new FileInputStream(zipFile)))) {
                ZipEntry entry;
                byte[] buf = new byte[64 * 1024];
                while ((entry = zis.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory()) continue;
                    PackFile spec = expected.get(name);
                    if (spec == null) continue;
                    if (name.startsWith("/") || name.contains("..")) {
                        throw new IOException("安装包内含非法路径");
                    }
                    File outFile = new File(staging, name);
                    String stagingPath = staging.getCanonicalPath();
                    String outPath = outFile.getCanonicalPath();
                    if (!outPath.startsWith(stagingPath + File.separator)) {
                        throw new IOException("安装包路径越界");
                    }
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("无法创建组件文件目录");
                    }
                    long written = 0;
                    try (OutputStream out = new BufferedOutputStream(new FileOutputStream(outFile))) {
                        int n;
                        while ((n = zis.read(buf)) > 0) {
                            written += n;
                            if (written > spec.size) {
                                throw new IOException("组件文件大小超出预期：" + name);
                            }
                            out.write(buf, 0, n);
                        }
                        out.flush();
                    }
                    extracted++;
                }
            }
            if (extracted != pack.files.length) {
                throw new IOException("安装包内容不完整（缺少组件文件）");
            }
            for (PackFile spec : pack.files) {
                File f = new File(staging, spec.path);
                if (!f.isFile() || f.length() != spec.size) {
                    throw new IOException("组件文件大小校验失败：" + spec.path);
                }
                if (!spec.sha256.equalsIgnoreCase(sha256(f))) {
                    throw new IOException("组件文件 SHA-256 校验失败：" + spec.path);
                }
                ensureExecutable(f);
            }
            File marker = new File(staging, READY_MARKER);
            try (FileOutputStream fos = new FileOutputStream(marker)) {
                fos.write((pack.version + "|" + pack.zipSha256).getBytes(StandardCharsets.UTF_8));
            }

            VERIFIED.remove(pack);
            if (pack == Pack.VECTOR) vectorNativeLoaded = false;
            if (pack == Pack.OCR) ocrNativeLoaded = false;
            File finalDir = getPackDir(app, pack);
            deleteRecursively(finalDir);
            if (!staging.renameTo(finalDir)) {
                throw new IOException("无法写入组件目录（请检查存储空间）");
            }
        } finally {
            if (zipFile.exists()) //noinspection ResultOfMethodCallIgnored
                zipFile.delete();
        }
    }

    private static boolean isNetworkFailure(Throwable t) {
        return t instanceof UnknownHostException
                || t instanceof ConnectException
                || t instanceof NoRouteToHostException
                || t instanceof SocketTimeoutException;
    }

    private static String safeMessage(Throwable t) {
        String msg = t == null ? null : t.getMessage();
        return TextUtils.isEmpty(msg) ? (t == null ? "未知错误" : t.getClass().getSimpleName()) : msg;
    }

    private static String sha256(File file) throws IOException {
        MessageDigest md;
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IOException("SHA-256 算法不可用", e);
        }
        try (InputStream in = new BufferedInputStream(new FileInputStream(file))) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] readAllBytes(File file) throws IOException {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static void ensureExecutable(File file) {
        if (file != null && file.isFile()) {
            //noinspection ResultOfMethodCallIgnored
            file.setReadable(true, false);
            //noinspection ResultOfMethodCallIgnored
            file.setExecutable(true, false);
        }
    }

    private static void notifyResult(Context app, Pack pack, PackStatus status) {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel channel = new NotificationChannel(
                        NOTIFY_CHANNEL, "识别组件下载", NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("向量模型与 OCR 识别组件下载状态");
                nm.createNotificationChannel(channel);
            }
            Intent intent = new Intent(app, FeaturePackActivity.class)
                    .putExtra(FeaturePackActivity.EXTRA_PACK, pack.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(app, 0x7000 + pack.ordinal(), intent, flags);
            boolean ongoing = status.isBusy();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(app, NOTIFY_CHANNEL)
                    .setSmallIcon(R.drawable.ic_miuix_refresh)
                    .setContentTitle(pack.displayName)
                    .setContentText(status.message)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(status.message))
                    .setContentIntent(pi)
                    .setAutoCancel(!ongoing)
                    .setOnlyAlertOnce(true)
                    .setOngoing(ongoing)
                    .setPriority(NotificationCompat.PRIORITY_LOW);
            nm.notify(0x7100 + pack.ordinal(), builder.build());
        } catch (Throwable ignored) {
            // 通知权限被关闭或 ROM 限制时不影响下载与功能降级。
        }
    }
}

package com.example.budgetapp.util;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.pm.PackageManager;
import android.view.accessibility.AccessibilityManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import rikka.shizuku.Shizuku;

public class ShizukuManager {

    private static String getAccessibilityServiceComponent(Context context) {
        return context.getPackageName() + "/com.google.android.accessibility.selecttospeak.SelectToSpeakService";
    }

    // 记录 Binder 是否已连接
    private static boolean isBinderReady = false;

    public static void setBinderReady(boolean ready) {
        isBinderReady = ready;
    }

    /**
     * 判断当前系统是否运行了 Shizuku 服务
     */
    public static boolean isShizukuAvailable() {
        if (isBinderReady) return true;
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 判断当前 App 是否获得了 Shizuku 的权限
     */
    public static boolean hasShizukuPermission() {
        if (!isShizukuAvailable()) {
            return false;
        }
        try {
            if (Shizuku.isPreV11()) {
                return false;
            }
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Shizuku 服务已运行且本应用已获得授权。
     */
    public static boolean isShizukuReady() {
        return isShizukuAvailable() && hasShizukuPermission();
    }

    public static void requestPermission(int requestCode) {
        if (isShizukuAvailable() && !hasShizukuPermission()) {
            Shizuku.requestPermission(requestCode);
        }
    }

    public static String execCommand(String command) {
        return execCommand(new String[]{"sh", "-c", command});
    }

    /**
     * 通过 Shizuku 执行命令并返回 stdout。命令失败时仍尽量返回已读取的输出。
     */
    public static String execCommand(String[] command) {
        try {
            Process process = newProcess(command);
            if (process == null) return null;

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }
            process.waitFor();
            return output.toString().trim();
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * 执行系统设置类命令，返回退出码是否成功。
     */
    public static boolean execCommandOk(String[] command) {
        try {
            Process process = newProcess(command);
            if (process == null) return false;
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }
            return process.waitFor() == 0;
        } catch (Throwable t) {
            t.printStackTrace();
            return false;
        }
    }

    /**
     * 纯 Shizuku 截图：直接调用系统 screencap，不需要 MediaProjection 授权弹窗。
     * 必须在后台线程调用。
     */
    public static Bitmap captureScreenshot() {
        if (!isShizukuReady()) return null;
        try {
            Process process = newProcess(new String[]{"screencap", "-p"});
            if (process == null) return null;
            Bitmap bitmap;
            try (InputStream inputStream = process.getInputStream()) {
                bitmap = BitmapFactory.decodeStream(inputStream);
            }
            process.waitFor();
            return bitmap;
        } catch (Throwable t) {
            t.printStackTrace();
            return null;
        }
    }

    private static Process newProcess(String[] command) throws Exception {
        Method newProcessMethod = Shizuku.class.getDeclaredMethod(
                "newProcess",
                String[].class,
                String[].class,
                String.class
        );
        newProcessMethod.setAccessible(true);
        return (Process) newProcessMethod.invoke(null, new Object[]{command, null, null});
    }

    public static boolean isAccessibilityRunning(Context context) {
        AccessibilityManager am = (AccessibilityManager) context.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null) return false;
        List<AccessibilityServiceInfo> enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        if (enabledServices != null) {
            String expectedPrefix = context.getPackageName() + "/";
            for (AccessibilityServiceInfo service : enabledServices) {
                String id = service.getId();
                if (id != null && id.startsWith(expectedPrefix) && id.contains("SelectToSpeakService")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean enableAccessibilityService(Context context) {
        if (!hasShizukuPermission()) return false;

        String currentServices = execCommand("settings get secure enabled_accessibility_services");
        Set<String> serviceSet = new LinkedHashSet<>();
        if (currentServices != null && !currentServices.isEmpty() && !"null".equalsIgnoreCase(currentServices)) {
            String[] split = currentServices.split(":");
            serviceSet.addAll(Arrays.asList(split));
        }

        serviceSet.add(getAccessibilityServiceComponent(context));
        String updatedServices = String.join(":", serviceSet);

        execCommand("settings put secure enabled_accessibility_services " + updatedServices);
        execCommand("settings put secure accessibility_enabled 1");

        return true;
    }

    public static void grantBackgroundKeepAlive(Context context) {
        if (!hasShizukuPermission()) return;

        String pkgName = context.getPackageName();
        execCommand("dumpsys deviceidle whitelist +" + pkgName);
        execCommand("cmd appops set " + pkgName + " RUN_IN_BACKGROUND allow");
        execCommand("cmd appops set " + pkgName + " RUN_ANY_IN_BACKGROUND allow");
        execCommand("pm grant " + pkgName + " android.permission.SYSTEM_ALERT_WINDOW");
    }
}

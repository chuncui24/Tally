package com.example.budgetapp.mcp;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/**
 * 本地 MCP 服务配置（SharedPreferences: "mcp_prefs"）。
 *
 * <ul>
 *     <li>enabled：默认 false，只有用户在设置中手动开启后才会持久化为 true；</li>
 *     <li>port：默认 8765，合法范围 1024..65535；</li>
 *     <li>token：默认空，首次启用（{@link #setEnabled(Context, boolean)} 传入 true）或首次启动服务时
 *     生成 32 位十六进制随机令牌（16 字节 SecureRandom，128 bit 熵）。</li>
 * </ul>
 *
 * 本类只负责读写配置，不启动/停止网络服务；服务生命周期见 {@link McpLocalServer}。
 */
public final class McpConfig {

    /** SharedPreferences 文件名 */
    public static final String PREFS_NAME = "mcp_prefs";
    /** 是否启用本地 MCP 服务（boolean，默认 false） */
    public static final String KEY_ENABLED = "enabled";
    /** 监听端口（int，默认 8765） */
    public static final String KEY_PORT = "port";
    /** 访问令牌（String，默认空） */
    public static final String KEY_TOKEN = "token";

    public static final int DEFAULT_PORT = 8765;
    public static final int MIN_PORT = 1024;
    public static final int MAX_PORT = 65535;

    /** 令牌长度：32 个十六进制字符 = 16 字节随机数 */
    private static final int TOKEN_BYTES = 16;
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final Object TOKEN_LOCK = new Object();
    private static final SecureRandom RANDOM = new SecureRandom();

    private McpConfig() {
    }

    private static SharedPreferences prefs(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (app == null) {
            app = ctx;
        }
        return app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** 端口是否在合法范围 1024..65535 内 */
    public static boolean isValidPort(int port) {
        return port >= MIN_PORT && port <= MAX_PORT;
    }

    /** 是否启用（默认 false） */
    public static boolean isEnabled(Context ctx) {
        if (ctx == null) {
            return false;
        }
        try {
            return prefs(ctx).getBoolean(KEY_ENABLED, false);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 设置启用状态。首次启用（enabled=true）时若尚无令牌，会自动生成并保存令牌。
     * 本方法只写配置，不会启动服务；启动请调用 {@link McpLocalServer#start(Context)}。
     */
    public static void setEnabled(Context ctx, boolean enabled) {
        if (ctx == null) {
            return;
        }
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (enabled) {
            ensureToken(ctx);
        }
    }

    /** 读取端口；未设置或存储值不合法时返回默认端口 8765 */
    public static int getPort(Context ctx) {
        if (ctx == null) {
            return DEFAULT_PORT;
        }
        try {
            int port = prefs(ctx).getInt(KEY_PORT, DEFAULT_PORT);
            return isValidPort(port) ? port : DEFAULT_PORT;
        } catch (Throwable t) {
            return DEFAULT_PORT;
        }
    }

    /**
     * 保存端口。
     *
     * @return true 表示端口合法且已写入；false 表示端口不合法或 context 为空（不会覆盖旧值）
     */
    public static boolean setPort(Context ctx, int port) {
        if (ctx == null || !isValidPort(port)) {
            return false;
        }
        try {
            return prefs(ctx).edit().putInt(KEY_PORT, port).commit();
        } catch (Throwable t) {
            return false;
        }
    }

    /** 读取令牌；未生成时返回空字符串（不会返回 null） */
    public static String getToken(Context ctx) {
        if (ctx == null) {
            return "";
        }
        try {
            String token = prefs(ctx).getString(KEY_TOKEN, "");
            return token == null ? "" : token;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * 确保存在令牌：已有非空令牌则原样返回，否则生成 32 位十六进制随机令牌并保存。
     *
     * @return 当前令牌（32 位十六进制）；context 为空或写入失败时返回空字符串
     */
    public static String ensureToken(Context ctx) {
        if (ctx == null) {
            return "";
        }
        synchronized (TOKEN_LOCK) {
            String existing = getToken(ctx);
            if (!existing.isEmpty()) {
                return existing;
            }
            String fresh = generateToken();
            try {
                boolean saved = prefs(ctx).edit().putString(KEY_TOKEN, fresh).commit();
                return saved ? fresh : "";
            } catch (Throwable t) {
                return "";
            }
        }
    }

    /**
     * 重新生成令牌（旧令牌立即失效）。不改变 enabled / port。
     *
     * @return 新的 32 位十六进制令牌；失败时返回空字符串
     */
    public static String resetToken(Context ctx) {
        if (ctx == null) {
            return "";
        }
        synchronized (TOKEN_LOCK) {
            String fresh = generateToken();
            try {
                boolean saved = prefs(ctx).edit().putString(KEY_TOKEN, fresh).commit();
                return saved ? fresh : "";
            } catch (Throwable t) {
                return "";
            }
        }
    }

    /** 生成 32 位小写十六进制随机字符串（16 字节 = 128 bit，SecureRandom） */
    private static String generateToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        char[] out = new char[TOKEN_BYTES * 2];
        for (int i = 0; i < TOKEN_BYTES; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }
}

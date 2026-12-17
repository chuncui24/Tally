package com.example.budgetapp.mcp;

import android.content.Context;
import android.util.Log;

import com.example.budgetapp.database.AppDatabase;
import com.example.budgetapp.database.AssetAccount;
import com.example.budgetapp.database.Transaction;
import com.example.budgetapp.util.CategoryManager;
import com.example.budgetapp.util.LedgerManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.time.DateTimeException;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.regex.Pattern;

/**
 * 本地只读 MCP 服务（Streamable HTTP 的最小实现：客户端 POST JSON-RPC 2.0 到 /mcp，服务端直接返回
 * application/json 的 JSON-RPC 响应，不使用 SSE 流）。
 *
 * <p>生命周期：{@link #start(Context)} 读取 {@link McpConfig}，仅当 enabled=true 时在 127.0.0.1 上监听；
 * {@link #stop()} 关闭监听与线程池。默认关闭，必须由用户在设置中手动开启。</p>
 *
 * <p>安全：只绑定回环地址 127.0.0.1；每个请求校验 {@code Authorization: Bearer <token>} 或
 * {@code X-MCP-Token: <token>}，令牌每次从 SharedPreferences 读取（resetToken 立即生效）。
 * 工具全部只读：只调用 DAO 的同步查询方法，不写数据库、不改业务逻辑。</p>
 *
 * <p>数据范围：与记账页 RecordFragment 一致，按 {@link LedgerManager#getEffectiveLedgerId(Context)}
 * 当前生效账本查询（多账本关闭时为总账本，即所有 includeInTotal=1 的账本）。</p>
 */
public final class McpLocalServer {

    private static final String TAG = "McpLocalServer";

    /** 服务标识（initialize.serverInfo.name / healthz.service） */
    public static final String SERVER_NAME = "buka-ledger-mcp";
    /** 服务版本 */
    public static final String SERVER_VERSION = "1.0.0";
    /** initialize 缺省协议版本 */
    public static final String DEFAULT_PROTOCOL_VERSION = "2025-03-26";
    /** 请求体上限：256KB */
    public static final int MAX_BODY_BYTES = 256 * 1024;
    /** list_transactions 默认条数 */
    private static final int DEFAULT_LIMIT = 20;
    /** list_transactions 最大条数 */
    private static final int MAX_LIMIT = 200;

    private static final int MAX_LINE_LENGTH = 8192;
    private static final int MAX_HEADERS = 100;
    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final int ACCEPT_TIMEOUT_MS = 1000;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final int BACKLOG = 50;

    private static final Pattern MONTH_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");
    private static final Pattern CONTENT_LENGTH_PATTERN = Pattern.compile("^[0-9]{1,10}$");

    private static final String INSTRUCTIONS =
            "布卡记账本地只读 MCP 服务。可用工具：list_transactions（查询交易记录，可按类型/分类/月份过滤）、"
                    + "get_summary（按月汇总收入、支出、结余与笔数）、list_categories（支出/收入分类及子分类）、"
                    + "list_assets（资产账户余额）。所有工具均为只读，不会修改账本数据；金额单位为账本原始数值，"
                    + "不做币种换算。";

    // ==================== 服务状态（受 McpLocalServer.class 锁保护写入） ====================

    private static volatile boolean running = false;
    private static volatile int boundPort = -1;
    private static volatile String lastError = "";
    private static volatile ServerSocket serverSocket;
    private static volatile ExecutorService clientPool;
    private static volatile Context appContext;
    private static final Set<Socket> activeClients =
            Collections.newSetFromMap(new ConcurrentHashMap<Socket, Boolean>());

    private McpLocalServer() {
    }

    // ==================== 生命周期 ====================

    /**
     * 启动服务。若已在运行会先停止再重启（配置可能已变化）。启动失败时记录 {@link #getLastError()} 并返回 false。
     * 当 {@link McpConfig#isEnabled(Context)} 为 false 时拒绝启动。
     */
    public static synchronized boolean start(Context ctx) {
        stop();
        lastError = "";
        if (ctx == null) {
            lastError = "启动失败：Context 为空";
            return false;
        }
        final Context app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        if (!McpConfig.isEnabled(app)) {
            lastError = "启动失败：本地 MCP 服务未启用";
            return false;
        }
        String token = McpConfig.ensureToken(app);
        if (token == null || token.isEmpty()) {
            lastError = "启动失败：无法生成或读取访问令牌";
            return false;
        }
        final int port = McpConfig.getPort(app);
        ServerSocket ss = null;
        ExecutorService pool = null;
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            InetAddress loopback = InetAddress.getByName("127.0.0.1");
            ss.bind(new InetSocketAddress(loopback, port), BACKLOG);
            ss.setSoTimeout(ACCEPT_TIMEOUT_MS);

            final ServerSocket listenSocket = ss;
            pool = Executors.newCachedThreadPool(new ThreadFactory() {
                @Override
                public Thread newThread(Runnable r) {
                    Thread t = new Thread(r, "McpLocalServer-worker");
                    t.setDaemon(true);
                    return t;
                }
            });
            final ExecutorService workers = pool;
            Thread acceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    acceptLoop(listenSocket, workers);
                }
            }, "McpLocalServer-accept");
            acceptThread.setDaemon(true);

            serverSocket = ss;
            clientPool = pool;
            appContext = app;
            boundPort = ss.getLocalPort();
            running = true;
            acceptThread.start();
            lastError = "";
            Log.i(TAG, "MCP server started on 127.0.0.1:" + boundPort);
            return true;
        } catch (Throwable e) {
            lastError = "启动失败（127.0.0.1:" + port + "）：" + e.getClass().getSimpleName()
                    + (e.getMessage() != null ? ": " + e.getMessage() : "");
            Log.e(TAG, "Failed to start MCP server on 127.0.0.1:" + port, e);
            if (ss != null) {
                try {
                    ss.close();
                } catch (Throwable ignored) {
                }
            }
            if (pool != null) {
                try {
                    pool.shutdownNow();
                } catch (Throwable ignored) {
                }
            }
            serverSocket = null;
            clientPool = null;
            appContext = null;
            boundPort = -1;
            running = false;
            return false;
        }
    }

    /** 停止服务：关闭监听 socket、线程池与活动连接，running 置 false。可重复调用。 */
    public static synchronized void stop() {
        boolean wasRunning = running || serverSocket != null;
        running = false;
        boundPort = -1;
        ServerSocket ss = serverSocket;
        serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (Throwable ignored) {
            }
        }
        ExecutorService pool = clientPool;
        clientPool = null;
        if (pool != null) {
            try {
                pool.shutdownNow();
            } catch (Throwable ignored) {
            }
        }
        for (Socket s : activeClients) {
            closeQuietly(s);
        }
        activeClients.clear();
        appContext = null;
        if (wasRunning) {
            Log.i(TAG, "MCP server stopped");
        }
    }

    /** 服务是否正在运行 */
    public static boolean isRunning() {
        ServerSocket ss = serverSocket;
        return running && ss != null && !ss.isClosed();
    }

    /** 当前绑定的端口；未运行返回 -1 */
    public static int getBoundPort() {
        return running ? boundPort : -1;
    }

    /** 最近一次启动失败的原因；无错误时为空字符串 */
    public static String getLastError() {
        String e = lastError;
        return e == null ? "" : e;
    }

    // ==================== 接入循环与连接处理 ====================

    private static void acceptLoop(ServerSocket listen, ExecutorService workers) {
        try {
            while (running && !listen.isClosed()) {
                Socket accepted = null;
                try {
                    accepted = listen.accept();
                } catch (SocketTimeoutException e) {
                    continue;
                } catch (IOException e) {
                    if (!running || listen.isClosed()) {
                        break;
                    }
                    Log.w(TAG, "accept failed: " + e.getMessage());
                    sleepQuietly(50);
                    continue;
                } catch (Throwable t) {
                    if (!running || listen.isClosed()) {
                        break;
                    }
                    Log.e(TAG, "accept error", t);
                    sleepQuietly(50);
                    continue;
                }
                final Socket client = accepted;
                if (client == null) {
                    continue;
                }
                if (!running) {
                    closeQuietly(client);
                    break;
                }
                activeClients.add(client);
                try {
                    workers.execute(new Runnable() {
                        @Override
                        public void run() {
                            handleClient(client);
                        }
                    });
                } catch (RejectedExecutionException e) {
                    activeClients.remove(client);
                    closeQuietly(client);
                } catch (Throwable t) {
                    activeClients.remove(client);
                    closeQuietly(client);
                    Log.w(TAG, "reject connection: " + t.getMessage());
                }
            }
        } finally {
            // 仅当退出的仍是当前监听 socket 时才收尾，避免误伤 start() 重启后的新实例
            synchronized (McpLocalServer.class) {
                if (serverSocket == listen) {
                    running = false;
                    boundPort = -1;
                    serverSocket = null;
                    try {
                        listen.close();
                    } catch (Throwable ignored) {
                    }
                    ExecutorService p = clientPool;
                    clientPool = null;
                    if (p != null) {
                        try {
                            p.shutdownNow();
                        } catch (Throwable ignored) {
                        }
                    }
                    for (Socket s : activeClients) {
                        closeQuietly(s);
                    }
                    activeClients.clear();
                }
            }
        }
    }

    private static void handleClient(Socket socket) {
        try {
            try {
                socket.setSoTimeout(READ_TIMEOUT_MS);
                socket.setTcpNoDelay(true);
            } catch (SocketException ignored) {
            }
            Context ctx = appContext;
            if (ctx == null) {
                return;
            }
            HttpRequest req;
            try {
                req = readRequest(socket.getInputStream(), socket.getOutputStream());
            } catch (HttpParseException e) {
                writeResponse(socket, e.status, errorJson(null, e.rpcCode, e.getMessage()));
                return;
            }

            if ("/healthz".equals(req.path)) {
                if (!"GET".equals(req.method)) {
                    writeResponse(socket, 405, errorJson(null, -32005, "Method not allowed; use GET /healthz"));
                    return;
                }
                if (!isAuthorized(req, ctx)) {
                    writeResponse(socket, 401, errorJson(null, -32001, "Unauthorized"));
                    return;
                }
                JSONObject health = new JSONObject();
                health.put("status", "ok");
                health.put("service", SERVER_NAME);
                health.put("version", SERVER_VERSION);
                writeResponse(socket, 200, health.toString());
                return;
            }

            if (!"/mcp".equals(req.path)) {
                writeResponse(socket, 404, errorJson(null, -32004, "Not found"));
                return;
            }
            if (!"POST".equals(req.method)) {
                writeResponse(socket, 405, errorJson(null, -32005, "Method not allowed; use POST /mcp"));
                return;
            }
            if (!isAuthorized(req, ctx)) {
                writeResponse(socket, 401, errorJson(null, -32001, "Unauthorized"));
                return;
            }

            String bodyText = req.body.length == 0 ? "" : new String(req.body, StandardCharsets.UTF_8);
            RpcResponse resp = processJsonRpc(bodyText, ctx);
            writeResponse(socket, resp.httpStatus, resp.body);
        } catch (SocketTimeoutException e) {
            Log.w(TAG, "Client connection timed out");
        } catch (Throwable t) {
            if (running) {
                Log.e(TAG, "Error handling client connection", t);
            }
            try {
                writeResponse(socket, 500, errorJson(null, -32603, "Internal error"));
            } catch (Throwable ignored) {
            }
        } finally {
            activeClients.remove(socket);
            closeQuietly(socket);
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void closeQuietly(Socket s) {
        if (s == null) {
            return;
        }
        try {
            s.close();
        } catch (Throwable ignored) {
        }
    }

    // ==================== HTTP 解析与响应 ====================

    private static final class HttpRequest {
        String method;
        String path;
        final Map<String, String> headers = new HashMap<>();
        byte[] body = new byte[0];
    }

    private static final class HttpParseException extends Exception {
        private static final long serialVersionUID = 1L;
        final int status;
        final int rpcCode;

        HttpParseException(int status, int rpcCode, String message) {
            super(message);
            this.status = status;
            this.rpcCode = rpcCode;
        }
    }

    private static final class RpcResponse {
        final int httpStatus;
        final String body; // null 表示空响应体（202）

        RpcResponse(int httpStatus, String body) {
            this.httpStatus = httpStatus;
            this.body = body;
        }
    }

    /** 从流中读取一行（以 \n 结尾，忽略 \r）；立即 EOF 返回 null。单行长度受 maxLength 限制。 */
    private static String readLine(InputStream in, int maxLength) throws IOException, HttpParseException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream(128);
        int c;
        boolean any = false;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            any = true;
            if (c == '\r') {
                continue;
            }
            if (buf.size() >= maxLength) {
                throw new HttpParseException(431, -32600, "Request line or header too long");
            }
            buf.write(c);
        }
        if (c == -1 && !any) {
            return null;
        }
        return buf.toString("ISO-8859-1");
    }

    /**
     * 手写最小 HTTP/1.1 解析：请求行 + 头部 + 按 Content-Length 读取的 body（≤ 256KB）。
     * 仅支持 identity 编码（不支持 chunked）；请求体按原始字节读取，UTF-8 解码在路由层完成。
     */
    private static HttpRequest readRequest(InputStream rawIn, OutputStream rawOut) throws IOException, HttpParseException {
        BufferedInputStream in = new BufferedInputStream(rawIn, 8192);
        HttpRequest req = new HttpRequest();

        String requestLine = readLine(in, MAX_LINE_LENGTH);
        if (requestLine == null) {
            throw new HttpParseException(400, -32600, "Empty request");
        }
        if (requestLine.isEmpty()) {
            throw new HttpParseException(400, -32600, "Malformed request line");
        }
        String[] parts = requestLine.split(" ");
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty()) {
            throw new HttpParseException(400, -32600, "Malformed request line");
        }
        req.method = parts[0];
        String target = parts[1];
        String version = parts[2];
        if (!"HTTP/1.1".equals(version) && !"HTTP/1.0".equals(version)) {
            throw new HttpParseException(505, -32600, "Unsupported HTTP version");
        }
        int q = target.indexOf('?');
        req.path = q >= 0 ? target.substring(0, q) : target;

        int headerCount = 0;
        int headerBytes = 0;
        while (true) {
            String line = readLine(in, MAX_LINE_LENGTH);
            if (line == null) {
                throw new HttpParseException(400, -32600, "Unexpected EOF while reading headers");
            }
            if (line.isEmpty()) {
                break;
            }
            headerBytes += line.length();
            if (headerBytes > MAX_HEADER_BYTES) {
                throw new HttpParseException(431, -32600, "Request headers too large");
            }
            if (++headerCount > MAX_HEADERS) {
                throw new HttpParseException(431, -32600, "Too many request headers");
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new HttpParseException(400, -32600, "Malformed request header");
            }
            String name = line.substring(0, colon).trim().toLowerCase(Locale.US);
            String value = line.substring(colon + 1).trim();
            if (name.isEmpty()) {
                throw new HttpParseException(400, -32600, "Malformed request header");
            }
            if (req.headers.containsKey(name)) {
                if ("content-length".equals(name) && !req.headers.get(name).equals(value)) {
                    throw new HttpParseException(400, -32600, "Conflicting Content-Length headers");
                }
                // 其它重复头部保留第一个
            } else {
                req.headers.put(name, value);
            }
        }

        String te = req.headers.get("transfer-encoding");
        if (te != null && !te.trim().isEmpty() && !"identity".equalsIgnoreCase(te.trim())) {
            throw new HttpParseException(400, -32600, "Transfer-Encoding is not supported; send Content-Length");
        }

        String expect = req.headers.get("expect");
        if (expect != null && "100-continue".equalsIgnoreCase(expect.trim())) {
            rawOut.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
            rawOut.flush();
        }

        long contentLength = 0L;
        String clHeader = req.headers.get("content-length");
        if (clHeader != null) {
            if (!CONTENT_LENGTH_PATTERN.matcher(clHeader).matches()) {
                throw new HttpParseException(400, -32600, "Invalid Content-Length");
            }
            try {
                contentLength = Long.parseLong(clHeader);
            } catch (NumberFormatException e) {
                throw new HttpParseException(400, -32600, "Invalid Content-Length");
            }
        }
        if (contentLength > MAX_BODY_BYTES) {
            throw new HttpParseException(413, -32600, "Request body too large (max " + MAX_BODY_BYTES + " bytes)");
        }
        if (contentLength > 0) {
            byte[] body = new byte[(int) contentLength];
            int offset = 0;
            while (offset < body.length) {
                int n = in.read(body, offset, body.length - offset);
                if (n < 0) {
                    throw new HttpParseException(400, -32600, "Incomplete request body");
                }
                offset += n;
            }
            req.body = body;
        }
        return req;
    }

    private static void writeResponse(Socket socket, int status, String jsonBody) throws IOException {
        byte[] bodyBytes = jsonBody == null ? new byte[0] : jsonBody.getBytes(StandardCharsets.UTF_8);
        StringBuilder sb = new StringBuilder(192);
        sb.append("HTTP/1.1 ").append(status).append(' ').append(reasonPhrase(status)).append("\r\n");
        sb.append("Content-Type: application/json; charset=utf-8\r\n");
        sb.append("Content-Length: ").append(bodyBytes.length).append("\r\n");
        sb.append("Connection: close\r\n");
        sb.append("Cache-Control: no-store\r\n");
        if (status == 401) {
            sb.append("WWW-Authenticate: Bearer realm=\"").append(SERVER_NAME).append("\"\r\n");
        }
        sb.append("\r\n");
        OutputStream out = socket.getOutputStream();
        out.write(sb.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (bodyBytes.length > 0) {
            out.write(bodyBytes);
        }
        out.flush();
    }

    private static String reasonPhrase(int status) {
        switch (status) {
            case 200:
                return "OK";
            case 202:
                return "Accepted";
            case 400:
                return "Bad Request";
            case 401:
                return "Unauthorized";
            case 404:
                return "Not Found";
            case 405:
                return "Method Not Allowed";
            case 413:
                return "Payload Too Large";
            case 431:
                return "Request Header Fields Too Large";
            case 500:
                return "Internal Server Error";
            case 505:
                return "HTTP Version Not Supported";
            default:
                return "Response";
        }
    }

    /** 校验 Authorization: Bearer &lt;token&gt; 或 X-MCP-Token；令牌每次从配置读取，resetToken 立即生效。 */
    private static boolean isAuthorized(HttpRequest req, Context ctx) {
        String expected = McpConfig.getToken(ctx);
        if (expected == null || expected.isEmpty()) {
            return false;
        }
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        // 1) Authorization: Bearer <token>
        String auth = req.headers.get("authorization");
        if (auth != null) {
            String trimmed = auth.trim();
            if (trimmed.length() > 7 && trimmed.substring(0, 7).equalsIgnoreCase("Bearer ")) {
                String provided = trimmed.substring(7).trim();
                if (!provided.isEmpty() && MessageDigest.isEqual(expectedBytes, provided.getBytes(StandardCharsets.UTF_8))) {
                    return true;
                }
            }
        }
        // 2) X-MCP-Token: <token>
        String alt = req.headers.get("x-mcp-token");
        if (alt != null) {
            String provided = alt.trim();
            if (!provided.isEmpty() && MessageDigest.isEqual(expectedBytes, provided.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    // ==================== JSON-RPC 分发 ====================

    private static final class RpcParamsException extends Exception {
        private static final long serialVersionUID = 1L;

        RpcParamsException(String message) {
            super(message);
        }
    }

    private static final class ToolException extends Exception {
        private static final long serialVersionUID = 1L;

        ToolException(String message) {
            super(message);
        }
    }

    private static String errorJson(Object id, int code, String message) {
        try {
            JSONObject err = new JSONObject();
            err.put("code", code);
            err.put("message", message == null ? "" : message);
            JSONObject resp = new JSONObject();
            resp.put("jsonrpc", "2.0");
            resp.put("id", id == null ? JSONObject.NULL : id);
            resp.put("error", err);
            return resp.toString();
        } catch (Throwable t) {
            return "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32603,\"message\":\"Internal error\"}}";
        }
    }

    private static RpcResponse okResponse(Object id, JSONObject result) throws JSONException {
        JSONObject resp = new JSONObject();
        resp.put("jsonrpc", "2.0");
        resp.put("id", id == null ? JSONObject.NULL : id);
        resp.put("result", result);
        return new RpcResponse(200, resp.toString());
    }

    private static RpcResponse processJsonRpc(String bodyText, Context ctx) {
        Object parsed;
        try {
            JSONTokener tokener = new JSONTokener(bodyText);
            parsed = tokener.nextValue();
            if (tokener.nextClean() != 0) {
                throw new JSONException("Unexpected trailing characters");
            }
        } catch (Throwable t) {
            return new RpcResponse(400, errorJson(null, -32700, "Parse error: request body is not valid JSON"));
        }
        if (!(parsed instanceof JSONObject)) {
            return new RpcResponse(400, errorJson(null, -32600, "Invalid Request: expected a JSON object"));
        }
        JSONObject req = (JSONObject) parsed;

        boolean hasId = req.has("id");
        Object id = JSONObject.NULL;
        if (hasId) {
            id = req.opt("id");
            if (id == null) {
                id = JSONObject.NULL;
            }
            if (id instanceof JSONObject || id instanceof JSONArray || id instanceof Boolean) {
                return new RpcResponse(400,
                        errorJson(null, -32600, "Invalid Request: id must be a string, number or null"));
            }
        }

        Object version = req.opt("jsonrpc");
        if (!(version instanceof String) || !"2.0".equals(version)) {
            return new RpcResponse(400, errorJson(id, -32600, "Invalid Request: jsonrpc must be \"2.0\""));
        }
        Object methodObj = req.opt("method");
        if (!(methodObj instanceof String) || ((String) methodObj).trim().isEmpty()) {
            return new RpcResponse(400, errorJson(id, -32600, "Invalid Request: method must be a non-empty string"));
        }
        String method = (String) methodObj;

        // 通知：任何 notifications/ 开头的方法，以及没有 id 的普通消息，一律 202 空响应体
        if (method.startsWith("notifications/") || !hasId) {
            return new RpcResponse(202, null);
        }

        try {
            if ("ping".equals(method)) {
                return okResponse(id, new JSONObject());
            }
            if ("initialize".equals(method)) {
                JSONObject params = paramsAsObject(req);
                String protocol = DEFAULT_PROTOCOL_VERSION;
                Object pv = params.opt("protocolVersion");
                if (pv instanceof String && !((String) pv).trim().isEmpty()) {
                    protocol = (String) pv;
                }
                JSONObject toolsCap = new JSONObject();
                toolsCap.put("listChanged", false);
                JSONObject capabilities = new JSONObject();
                capabilities.put("tools", toolsCap);
                JSONObject serverInfo = new JSONObject();
                serverInfo.put("name", SERVER_NAME);
                serverInfo.put("version", SERVER_VERSION);
                JSONObject result = new JSONObject();
                result.put("protocolVersion", protocol);
                result.put("capabilities", capabilities);
                result.put("serverInfo", serverInfo);
                result.put("instructions", INSTRUCTIONS);
                return okResponse(id, result);
            }
            if ("tools/list".equals(method)) {
                JSONObject result = new JSONObject();
                result.put("tools", buildTools());
                return okResponse(id, result);
            }
            if ("tools/call".equals(method)) {
                return handleToolsCall(id, req, ctx);
            }
            return new RpcResponse(200, errorJson(id, -32601, "Method not found: " + method));
        } catch (RpcParamsException e) {
            return new RpcResponse(200, errorJson(id, -32602, e.getMessage()));
        } catch (Throwable t) {
            Log.e(TAG, "JSON-RPC handling failed for method " + method, t);
            return new RpcResponse(500, errorJson(id, -32603, "Internal error"));
        }
    }

    private static JSONObject paramsAsObject(JSONObject req) throws RpcParamsException {
        if (!req.has("params") || req.isNull("params")) {
            return new JSONObject();
        }
        Object p = req.opt("params");
        if (p instanceof JSONObject) {
            return (JSONObject) p;
        }
        throw new RpcParamsException("Invalid params: params must be an object");
    }

    private static RpcResponse handleToolsCall(Object id, JSONObject req, Context ctx) throws JSONException, RpcParamsException {
        JSONObject params = paramsAsObject(req);
        Object nameObj = params.opt("name");
        if (!(nameObj instanceof String) || ((String) nameObj).trim().isEmpty()) {
            throw new RpcParamsException("Invalid params: tools/call requires params.name");
        }
        String name = (String) nameObj;
        Object argsObj = params.opt("arguments");
        JSONObject arguments;
        if (argsObj == null || argsObj == JSONObject.NULL) {
            arguments = new JSONObject();
        } else if (argsObj instanceof JSONObject) {
            arguments = (JSONObject) argsObj;
        } else {
            throw new RpcParamsException("Invalid params: arguments must be an object");
        }
        if (!isKnownTool(name)) {
            return new RpcResponse(200, errorJson(id, -32602, "Unknown tool: " + name));
        }
        try {
            String text;
            if ("list_transactions".equals(name)) {
                text = toolListTransactions(ctx, arguments).toString();
            } else if ("get_summary".equals(name)) {
                text = toolGetSummary(ctx, arguments).toString();
            } else if ("list_categories".equals(name)) {
                text = toolListCategories(ctx, arguments).toString();
            } else {
                text = toolListAssets(ctx, arguments).toString();
            }
            JSONObject block = new JSONObject();
            block.put("type", "text");
            block.put("text", text);
            JSONArray content = new JSONArray();
            content.put(block);
            JSONObject result = new JSONObject();
            result.put("content", content);
            result.put("isError", false);
            return okResponse(id, result);
        } catch (ToolException te) {
            return okResponse(id, toolErrorResult(te.getMessage()));
        } catch (Throwable t) {
            Log.e(TAG, "Tool execution failed: " + name, t);
            return new RpcResponse(500, errorJson(id, -32603, "Internal error while executing tool: " + name));
        }
    }

    private static JSONObject toolErrorResult(String message) throws JSONException {
        JSONObject errBody = new JSONObject();
        errBody.put("error", message == null ? "Invalid arguments" : message);
        JSONObject block = new JSONObject();
        block.put("type", "text");
        block.put("text", errBody.toString());
        JSONArray content = new JSONArray();
        content.put(block);
        JSONObject result = new JSONObject();
        result.put("content", content);
        result.put("isError", true);
        return result;
    }

    private static boolean isKnownTool(String name) {
        return "list_transactions".equals(name) || "get_summary".equals(name)
                || "list_categories".equals(name) || "list_assets".equals(name);
    }

    // ==================== 工具定义（tools/list） ====================

    private static JSONObject readOnlyAnnotations() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("readOnlyHint", true);
        return o;
    }

    private static JSONObject stringSchema(String description) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("type", "string");
        o.put("description", description);
        return o;
    }

    private static JSONArray buildTools() throws JSONException {
        JSONArray tools = new JSONArray();

        // a) list_transactions
        JSONObject listTx = new JSONObject();
        listTx.put("name", "list_transactions");
        listTx.put("description",
                "按时间倒序列出账本中的交易记录（只读）。可按类型、一级分类（精确匹配）和月份过滤。"
                        + "返回 JSON 数组，每条包含 id、date(yyyy-MM-dd HH:mm)、type(expense/income/transfer)、"
                        + "typeCode(原始类型码 0/1/2)、amount、category、subCategory、note、currencySymbol、"
                        + "assetId、accountName、settled。转账判定：type==2 或 category==\"资产互转\"。");
        JSONObject limitSchema = new JSONObject();
        limitSchema.put("type", "integer");
        limitSchema.put("description", "返回条数上限，默认 20，最大 200（超过 200 按 200 处理）");
        limitSchema.put("minimum", 1);
        limitSchema.put("maximum", MAX_LIMIT);
        limitSchema.put("default", DEFAULT_LIMIT);
        JSONObject typeSchema = new JSONObject();
        typeSchema.put("type", "string");
        typeSchema.put("enum", new JSONArray().put("expense").put("income").put("transfer"));
        typeSchema.put("description", "交易类型过滤：expense=支出，income=收入，transfer=转账/资产互转");
        JSONObject monthSchema = new JSONObject();
        monthSchema.put("type", "string");
        monthSchema.put("description", "月份过滤，格式 yyyy-MM，例如 2026-12");
        monthSchema.put("pattern", "^\\d{4}-(0[1-9]|1[0-2])$");
        JSONObject listTxProps = new JSONObject();
        listTxProps.put("limit", limitSchema);
        listTxProps.put("type", typeSchema);
        listTxProps.put("category", stringSchema("一级分类精确匹配，例如 餐饮"));
        listTxProps.put("month", monthSchema);
        JSONObject listTxSchema = new JSONObject();
        listTxSchema.put("type", "object");
        listTxSchema.put("properties", listTxProps);
        listTxSchema.put("additionalProperties", false);
        listTx.put("inputSchema", listTxSchema);
        listTx.put("annotations", readOnlyAnnotations());
        tools.put(listTx);

        // b) get_summary
        JSONObject summary = new JSONObject();
        summary.put("name", "get_summary");
        summary.put("description",
                "按月汇总收入合计、支出合计、结余和笔数（只读，默认当月）。口径与记账页 RecordFragment.calculateMonthTotals 对齐："
                        + "type==1 为收入、type==0 为支出，type==2 或 category==\"资产互转\" 的转账不计入收支；"
                        + "金额直接累加账本 amount（不做币种换算），结果四舍五入到 2 位小数。返回字段：month、income、expense、"
                        + "balance(=income-expense)、count(计入收支的笔数，不含转账)、incomeCount、expenseCount、transferCount、"
                        + "overtimeIncome(收入中分类为\"加班\"的金额，仅作明细，已包含在 income 内)。");
        JSONObject summaryProps = new JSONObject();
        summaryProps.put("month", monthSchema);
        JSONObject summarySchema = new JSONObject();
        summarySchema.put("type", "object");
        summarySchema.put("properties", summaryProps);
        summarySchema.put("additionalProperties", false);
        summary.put("inputSchema", summarySchema);
        summary.put("annotations", readOnlyAnnotations());
        tools.put(summary);

        // c) list_categories
        JSONObject categories = new JSONObject();
        categories.put("name", "list_categories");
        categories.put("description",
                "列出当前配置的支出分类、收入分类及每个分类的子分类（只读）。"
                        + "返回 {\"expense\":[{\"name\":...,\"subCategories\":[...]}],\"income\":[...]}。");
        JSONObject emptySchema = new JSONObject();
        emptySchema.put("type", "object");
        emptySchema.put("properties", new JSONObject());
        emptySchema.put("additionalProperties", false);
        categories.put("inputSchema", emptySchema);
        categories.put("annotations", readOnlyAnnotations());
        tools.put(categories);

        // d) list_assets
        JSONObject assets = new JSONObject();
        assets.put("name", "list_assets");
        assets.put("description",
                "列出全部资产账户（只读）。返回 JSON 数组，每条包含 id、name、type(0资产/1负债/2借出/3理财/4分期)、"
                        + "typeName、typeLabel、balance(账户存储金额 amount)、currencySymbol、includedInTotal；"
                        + "分期账户(type==4)额外返回 remainingAmount(剩余待还) 与 totalAmount(总额)。");
        JSONObject assetsSchema = new JSONObject();
        assetsSchema.put("type", "object");
        assetsSchema.put("properties", new JSONObject());
        assetsSchema.put("additionalProperties", false);
        assets.put("inputSchema", assetsSchema);
        assets.put("annotations", readOnlyAnnotations());
        tools.put(assets);

        return tools;
    }

    // ==================== 工具实现（全部只读） ====================

    private static void rejectUnknownArgs(JSONObject args, String... allowed) throws ToolException {
        Iterator<String> it = args.keys();
        while (it.hasNext()) {
            String key = it.next();
            boolean ok = false;
            for (String a : allowed) {
                if (a.equals(key)) {
                    ok = true;
                    break;
                }
            }
            if (!ok) {
                throw new ToolException("未知参数: " + key);
            }
        }
    }

    private static String optStringArg(JSONObject args, String key) throws ToolException {
        if (!args.has(key) || args.isNull(key)) {
            return null;
        }
        Object v = args.opt(key);
        if (!(v instanceof String)) {
            throw new ToolException("参数 " + key + " 必须为字符串");
        }
        return (String) v;
    }

    private static int parseLimit(JSONObject args) throws ToolException {
        if (!args.has("limit") || args.isNull("limit")) {
            return DEFAULT_LIMIT;
        }
        Object v = args.opt("limit");
        long value;
        if (v instanceof Integer || v instanceof Long || v instanceof Short || v instanceof Byte) {
            value = ((Number) v).longValue();
        } else {
            throw new ToolException("参数 limit 必须为整数");
        }
        if (value < 1) {
            throw new ToolException("参数 limit 必须为不小于 1 的整数");
        }
        if (value > MAX_LIMIT) {
            value = MAX_LIMIT;
        }
        return (int) value;
    }

    private static final class MonthRange {
        final long startMillis;
        final long endMillis;
        final String month;

        MonthRange(long startMillis, long endMillis, String month) {
            this.startMillis = startMillis;
            this.endMillis = endMillis;
            this.month = month;
        }
    }

    private static MonthRange rangeOf(YearMonth ym) {
        ZoneId zone = ZoneId.systemDefault();
        long start = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long end = ym.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L;
        return new MonthRange(start, end, ym.toString());
    }

    private static MonthRange parseMonthArg(String month) throws ToolException {
        if (month == null || !MONTH_PATTERN.matcher(month).matches()) {
            throw new ToolException("参数 month 必须为 yyyy-MM 格式（例如 2026-12）");
        }
        try {
            return rangeOf(YearMonth.parse(month));
        } catch (DateTimeException e) {
            throw new ToolException("参数 month 不是有效的月份: " + month);
        }
    }

    private static String formatDateTime(long millis) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        return fmt.format(new Date(millis));
    }

    private static double round2(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return 0.0;
        }
        return Math.round(v * 100.0) / 100.0;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static boolean isTransfer(Transaction t) {
        return t.type == 2 || "资产互转".equals(t.category);
    }

    private static String transactionTypeLabel(Transaction t) {
        if (isTransfer(t)) {
            return "transfer";
        }
        if (t.type == 0) {
            return "expense";
        }
        if (t.type == 1) {
            return "income";
        }
        return "unknown";
    }

    /**
     * 与 RecordFragment 相同的查询：当前生效账本 + 时间范围（闭区间，毫秒）。
     * 使用 DAO 已有的同步方法 getTransactionsByRangeAndLedgerSync，无需 LiveData。
     */
    private static List<Transaction> queryTransactions(Context ctx, long start, long end) {
        AppDatabase db = AppDatabase.getDatabase(ctx);
        long ledgerId;
        try {
            ledgerId = LedgerManager.getEffectiveLedgerId(ctx);
        } catch (Throwable t) {
            ledgerId = LedgerManager.TOTAL_LEDGER_ID;
        }
        List<Transaction> list = db.transactionDao().getTransactionsByRangeAndLedgerSync(start, end, ledgerId);
        return list == null ? new ArrayList<Transaction>() : list;
    }

    private static Map<Integer, String> loadAssetNames(Context ctx) {
        Map<Integer, String> map = new HashMap<>();
        try {
            List<AssetAccount> assets = AppDatabase.getDatabase(ctx).assetAccountDao().getAllAssetsSync();
            if (assets != null) {
                for (AssetAccount a : assets) {
                    if (a != null && a.name != null) {
                        map.put(a.id, a.name);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "loadAssetNames failed: " + t.getMessage());
        }
        return map;
    }

    private static JSONObject transactionToJson(Transaction t, Map<Integer, String> assetNames) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("date", formatDateTime(t.date));
        o.put("type", transactionTypeLabel(t));
        o.put("typeCode", t.type);
        o.put("amount", t.amount);
        o.put("category", nz(t.category));
        o.put("subCategory", nz(t.subCategory));
        o.put("note", nz(t.note));
        o.put("currencySymbol", nz(t.currencySymbol));
        o.put("assetId", t.assetId);
        String assetName = assetNames.get(t.assetId);
        o.put("accountName", assetName != null ? assetName : JSONObject.NULL);
        o.put("settled", t.isSettled);
        return o;
    }

    private static JSONArray toolListTransactions(Context ctx, JSONObject args) throws ToolException, JSONException {
        rejectUnknownArgs(args, "limit", "type", "category", "month");
        int limit = parseLimit(args);

        String typeFilter = optStringArg(args, "type");
        if (typeFilter != null) {
            typeFilter = typeFilter.trim();
            if (!"expense".equals(typeFilter) && !"income".equals(typeFilter) && !"transfer".equals(typeFilter)) {
                throw new ToolException("参数 type 只能为 expense、income 或 transfer");
            }
        }
        String categoryFilter = optStringArg(args, "category");
        if (categoryFilter != null) {
            categoryFilter = categoryFilter.trim();
            if (categoryFilter.isEmpty()) {
                categoryFilter = null;
            }
        }
        String monthArg = optStringArg(args, "month");
        MonthRange month = null;
        if (monthArg != null) {
            month = parseMonthArg(monthArg.trim());
        }

        long start = month != null ? month.startMillis : Long.MIN_VALUE;
        long end = month != null ? month.endMillis : Long.MAX_VALUE;
        List<Transaction> all = queryTransactions(ctx, start, end);

        List<Transaction> filtered = new ArrayList<>();
        for (Transaction t : all) {
            if (t == null) {
                continue;
            }
            boolean transfer = isTransfer(t);
            if (typeFilter != null) {
                if ("transfer".equals(typeFilter)) {
                    if (!transfer) {
                        continue;
                    }
                } else if ("expense".equals(typeFilter)) {
                    if (transfer || t.type != 0) {
                        continue;
                    }
                } else {
                    if (transfer || t.type != 1) {
                        continue;
                    }
                }
            }
            if (categoryFilter != null && !categoryFilter.equals(t.category)) {
                continue;
            }
            filtered.add(t);
        }
        Collections.sort(filtered, (a, b) -> {
            int c = Long.compare(b.date, a.date);
            if (c != 0) {
                return c;
            }
            return Integer.compare(b.id, a.id);
        });

        Map<Integer, String> assetNames = loadAssetNames(ctx);
        JSONArray out = new JSONArray();
        int n = Math.min(limit, filtered.size());
        for (int i = 0; i < n; i++) {
            out.put(transactionToJson(filtered.get(i), assetNames));
        }
        return out;
    }

    /**
     * 月度汇总。逐条累加原始 amount（与 RecordFragment.calculateMonthTotals 的金额处理一致）：
     * type==2 或 category=="资产互转" 跳过；type==1 计入收入；type==0 计入支出；其它类型忽略。
     * 注：RecordFragment 会把收入中 category=="加班" 的金额单独累计到加班栏，这里按需求
     * “type==1 为收入”统一计入 income，并额外给出 overtimeIncome 明细。
     */
    private static JSONObject toolGetSummary(Context ctx, JSONObject args) throws ToolException, JSONException {
        rejectUnknownArgs(args, "month");
        String monthArg = optStringArg(args, "month");
        MonthRange range;
        if (monthArg == null || monthArg.trim().isEmpty()) {
            range = rangeOf(YearMonth.now());
        } else {
            range = parseMonthArg(monthArg.trim());
        }

        List<Transaction> list = queryTransactions(ctx, range.startMillis, range.endMillis);
        double income = 0.0;
        double expense = 0.0;
        double overtimeIncome = 0.0;
        int incomeCount = 0;
        int expenseCount = 0;
        int overtimeCount = 0;
        int transferCount = 0;
        for (Transaction t : list) {
            if (t == null) {
                continue;
            }
            if (isTransfer(t)) {
                transferCount++;
                continue;
            }
            if (t.type == 1) {
                income += t.amount;
                incomeCount++;
                if ("加班".equals(t.category)) {
                    overtimeIncome += t.amount;
                    overtimeCount++;
                }
            } else if (t.type == 0) {
                expense += t.amount;
                expenseCount++;
            }
        }
        income = round2(income);
        expense = round2(expense);
        JSONObject result = new JSONObject();
        result.put("month", range.month);
        result.put("income", income);
        result.put("expense", expense);
        result.put("balance", round2(income - expense));
        result.put("count", incomeCount + expenseCount);
        result.put("incomeCount", incomeCount);
        result.put("expenseCount", expenseCount);
        result.put("transferCount", transferCount);
        result.put("overtimeIncome", round2(overtimeIncome));
        result.put("overtimeCount", overtimeCount);
        return result;
    }

    private static JSONArray categoriesToJson(Context ctx, List<String> names) throws JSONException {
        JSONArray arr = new JSONArray();
        if (names == null) {
            return arr;
        }
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            JSONObject o = new JSONObject();
            o.put("name", name.trim());
            JSONArray subs = new JSONArray();
            List<String> subList = CategoryManager.getSubCategories(ctx, name);
            if (subList != null) {
                for (String s : subList) {
                    if (s != null && !s.trim().isEmpty()) {
                        subs.put(s.trim());
                    }
                }
            }
            o.put("subCategories", subs);
            arr.put(o);
        }
        return arr;
    }

    private static JSONObject toolListCategories(Context ctx, JSONObject args) throws ToolException, JSONException {
        rejectUnknownArgs(args);
        JSONObject result = new JSONObject();
        result.put("expense", categoriesToJson(ctx, CategoryManager.getExpenseCategories(ctx)));
        result.put("income", categoriesToJson(ctx, CategoryManager.getIncomeCategories(ctx)));
        return result;
    }

    private static String assetTypeName(int type) {
        switch (type) {
            case 0:
                return "asset";
            case 1:
                return "liability";
            case 2:
                return "lending";
            case 3:
                return "investment";
            case 4:
                return "installment";
            default:
                return "unknown";
        }
    }

    private static String assetTypeLabel(int type) {
        switch (type) {
            case 0:
                return "资产";
            case 1:
                return "负债";
            case 2:
                return "借出";
            case 3:
                return "理财";
            case 4:
                return "分期";
            default:
                return "未知";
        }
    }

    private static JSONArray toolListAssets(Context ctx, JSONObject args) throws ToolException, JSONException {
        rejectUnknownArgs(args);
        List<AssetAccount> assets = AppDatabase.getDatabase(ctx).assetAccountDao().getAllAssetsSync();
        JSONArray arr = new JSONArray();
        if (assets == null) {
            return arr;
        }
        for (AssetAccount a : assets) {
            if (a == null) {
                continue;
            }
            JSONObject o = new JSONObject();
            o.put("id", a.id);
            o.put("name", nz(a.name));
            o.put("type", a.type);
            o.put("typeName", assetTypeName(a.type));
            o.put("typeLabel", assetTypeLabel(a.type));
            o.put("balance", a.amount);
            o.put("currencySymbol", a.currencySymbol == null ? "¥" : a.currencySymbol);
            o.put("includedInTotal", a.isIncludedInTotal);
            if (a.type == 4) {
                try {
                    o.put("remainingAmount", round2(a.getRemainingAmount()));
                    o.put("totalAmount", round2(a.getTotalAmount()));
                } catch (Throwable ignored) {
                }
            }
            arr.put(o);
        }
        return arr;
    }
}

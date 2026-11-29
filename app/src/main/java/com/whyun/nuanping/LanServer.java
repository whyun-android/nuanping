package com.whyun.nuanping;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 局域网控制：一个最小的 HTTP/1.1 服务，接口见 docs/agent-api.md。
 * 只接受私有地址的连接；除 /info 和 /pair 外都要配对得到的令牌。
 * 服务跟着应用进程走，不做前台服务和保活。
 */
final class LanServer {
    static final int PORT_FIRST = 7676;
    static final int PORT_LAST = 7680;
    static final String NSD_TYPE = "_nuanping._tcp";
    static final int MAX_CLIENTS = 8;
    static final int MAX_CODE_ATTEMPTS = 5;
    static final long CODE_TTL = 5 * 60 * 1000L;

    private static final int MAX_HEADER = 8 * 1024;
    private static final int MAX_BODY = 64 * 1024;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset LATIN1 = Charset.forName("ISO-8859-1");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface PairListener {
        /** 在主线程回调。 */
        void paired(String client);
    }

    /** 已配对的客户端，给设置页显示。 */
    static final class Client {
        final String hash;
        final String name;
        final long lastUsed;

        Client(String hash, String name, long lastUsed) {
            this.hash = hash;
            this.name = name;
            this.lastUsed = lastUsed;
        }
    }

    static final class Request {
        String method;
        String path;
        final Map<String, String> query = new HashMap<>();
        final Map<String, String> headers = new HashMap<>();
        String body = "";
    }

    static final class Response {
        final int status;
        final JSONObject body;

        Response(int status, JSONObject body) {
            this.status = status;
            this.body = body;
        }
    }

    private static LanServer instance;

    static synchronized LanServer get(Context ctx) {
        if (instance == null) instance = new LanServer(ctx.getApplicationContext());
        return instance;
    }

    private final Context ctx;
    private final Prefs prefs;
    private final LanApi api;
    private final SecureRandom random = new SecureRandom();

    private ServerSocket server;
    private ExecutorService pool;
    private volatile int port = -1;

    private NsdManager.RegistrationListener nsdListener;
    private BroadcastReceiver netRx;

    private String code;
    private long codeExpiry;
    private int codeAttempts;
    private boolean codeBurned;
    private PairListener pairListener;

    private LanServer(Context ctx) {
        this.ctx = ctx;
        this.prefs = new Prefs(ctx);
        this.api = new LanApi(ctx, this);
    }

    // ---------- 启停 ----------

    /** 按设置启动或停止。 */
    synchronized void sync() {
        if (prefs.lanOn()) start();
        else stop();
    }

    private void start() {
        if (server != null) return;
        for (int p = PORT_FIRST; p <= PORT_LAST; p++) {
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(p), 8);
                server = s;
                port = p;
                break;
            } catch (IOException ignored) {
            }
        }
        if (server == null) return;
        pool = Executors.newFixedThreadPool(3);
        final ServerSocket s = server;
        final ExecutorService ex = pool;
        Thread t = new Thread(() -> acceptLoop(s, ex), "lan-server");
        t.setDaemon(true);
        t.start();
        registerNsd();
        registerNetReceiver();
    }

    private void stop() {
        if (server == null) return;
        try {
            server.close();
        } catch (IOException ignored) {
        }
        server = null;
        port = -1;
        pool.shutdownNow();
        pool = null;
        unregisterNsd();
        if (netRx != null) {
            try {
                ctx.unregisterReceiver(netRx);
            } catch (Exception ignored) {
            }
            netRx = null;
        }
        closePairing();
    }

    int port() { return port; }

    /** 设置页显示的地址，例如 http://192.168.1.23:7676；没有局域网地址或服务没运行时返回 null。 */
    String address() {
        String ip = localIp();
        int p = port;
        if (ip == null || p < 0) return null;
        return "http://" + ip + ":" + p;
    }

    static String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // ---------- 自动发现（NSD / mDNS） ----------

    private void registerNsd() {
        try {
            NsdManager nsd = (NsdManager) ctx.getSystemService(Context.NSD_SERVICE);
            if (nsd == null) return;
            NsdServiceInfo info = new NsdServiceInfo();
            String name = prefs.homeName();
            info.setServiceName(name != null ? name : ctx.getString(R.string.app_name));
            info.setServiceType(NSD_TYPE);
            info.setPort(port);
            nsdListener = new NsdManager.RegistrationListener() {
                @Override public void onRegistrationFailed(NsdServiceInfo s, int err) {}
                @Override public void onUnregistrationFailed(NsdServiceInfo s, int err) {}
                @Override public void onServiceRegistered(NsdServiceInfo s) {}
                @Override public void onServiceUnregistered(NsdServiceInfo s) {}
            };
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, nsdListener);
        } catch (Exception e) {
            nsdListener = null;
        }
    }

    private void unregisterNsd() {
        if (nsdListener == null) return;
        try {
            NsdManager nsd = (NsdManager) ctx.getSystemService(Context.NSD_SERVICE);
            if (nsd != null) nsd.unregisterService(nsdListener);
        } catch (Exception ignored) {
        }
        nsdListener = null;
    }

    /** 桌面名称变了，或者换了网络：重新广播。 */
    synchronized void refreshNsd() {
        if (server == null) return;
        unregisterNsd();
        registerNsd();
    }

    @SuppressWarnings("deprecation")
    private void registerNetReceiver() {
        netRx = new BroadcastReceiver() {
            private boolean first = true;

            @Override
            public void onReceive(Context c, Intent i) {
                // 注册时系统会立刻补发一次当前状态，忽略这一次
                if (first) {
                    first = false;
                    return;
                }
                refreshNsd();
            }
        };
        ctx.registerReceiver(netRx, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
    }

    // ---------- 配对和令牌 ----------

    /** 在电视上显示配对码时调用，返回 6 位配对码。 */
    synchronized String openPairing(PairListener l) {
        code = String.format(Locale.US, "%06d", random.nextInt(1000000));
        codeExpiry = System.currentTimeMillis() + CODE_TTL;
        codeAttempts = 0;
        codeBurned = false;
        pairListener = l;
        return code;
    }

    synchronized void closePairing() {
        code = null;
        codeBurned = false;
        pairListener = null;
    }

    synchronized boolean pairingActive() {
        return code != null && !codeBurned && System.currentTimeMillis() < codeExpiry;
    }

    /** 用配对码换令牌。失败时抛出 LanApi.ApiError。 */
    synchronized String pair(String tryCode, String client) throws LanApi.ApiError {
        if (code == null || System.currentTimeMillis() >= codeExpiry) {
            throw new LanApi.ApiError(503, "pairing_closed", null,
                    "no pairing code is shown on the TV; choose \"Pair new device\" in NuanPing settings");
        }
        if (codeBurned) {
            throw new LanApi.ApiError(429, "too_many_attempts", null,
                    "too many wrong codes; show a new pairing code on the TV");
        }
        if (!code.equals(tryCode)) {
            codeAttempts++;
            if (codeAttempts >= MAX_CODE_ATTEMPTS) codeBurned = true;
            throw new LanApi.ApiError(403, "bad_code", "code", "wrong pairing code");
        }
        JSONArray clients = readClients();
        if (clients.length() >= MAX_CLIENTS) {
            throw new LanApi.ApiError(409, "conflict", null,
                    "too many paired devices (" + MAX_CLIENTS + "); remove one in NuanPing settings first");
        }
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        String token = hex(raw);
        long now = System.currentTimeMillis();
        try {
            clients.put(new JSONObject()
                    .put("hash", sha256(token))
                    .put("client", client)
                    .put("created", now)
                    .put("lastUsed", now));
        } catch (JSONException e) {
            throw new LanApi.ApiError(500, "internal", null, e.toString());
        }
        prefs.setLanClients(clients.toString());
        final PairListener l = pairListener;
        code = null;
        pairListener = null;
        if (l != null) MAIN.post(() -> l.paired(client));
        return token;
    }

    /** 校验令牌；有效时顺便更新最近使用时间（最多每分钟写一次）。 */
    synchronized boolean checkToken(String token) {
        if (token == null || token.isEmpty()) return false;
        String h = sha256(token);
        JSONArray clients = readClients();
        for (int i = 0; i < clients.length(); i++) {
            JSONObject c = clients.optJSONObject(i);
            if (c == null || !h.equals(c.optString("hash"))) continue;
            long now = System.currentTimeMillis();
            if (now - c.optLong("lastUsed") > 60 * 1000L) {
                try {
                    c.put("lastUsed", now);
                    prefs.setLanClients(clients.toString());
                } catch (JSONException ignored) {
                }
            }
            return true;
        }
        return false;
    }

    synchronized void revokeToken(String token) {
        revoke(sha256(token));
    }

    synchronized void revoke(String hash) {
        JSONArray clients = readClients();
        JSONArray out = new JSONArray();
        for (int i = 0; i < clients.length(); i++) {
            JSONObject c = clients.optJSONObject(i);
            if (c != null && !hash.equals(c.optString("hash"))) out.put(c);
        }
        prefs.setLanClients(out.toString());
    }

    synchronized List<Client> clients() {
        JSONArray arr = readClients();
        List<Client> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject c = arr.optJSONObject(i);
            if (c != null) out.add(new Client(c.optString("hash"), c.optString("client"), c.optLong("lastUsed")));
        }
        return out;
    }

    private JSONArray readClients() {
        try {
            return new JSONArray(prefs.lanClients());
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static String sha256(String s) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(UTF8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x & 0xff));
        return sb.toString();
    }

    // ---------- 设置改动后刷新界面 ----------

    /** 接口改了设置：让正在显示的界面刷新。 */
    static void notifyChanged() {
        MAIN.post(BaseActivity::onExternalChange);
    }

    // ---------- HTTP ----------

    private void acceptLoop(ServerSocket s, ExecutorService ex) {
        while (!s.isClosed()) {
            final Socket c;
            try {
                c = s.accept();
            } catch (IOException e) {
                return;
            }
            if (!allowedPeer(c.getInetAddress())) {
                closeQuietly(c);
                continue;
            }
            try {
                ex.execute(() -> serve(c));
            } catch (RejectedExecutionException e) {
                closeQuietly(c);
            }
        }
    }

    /** 只接受本机和私有地址（10/8、172.16/12、192.168/16、169.254/16、IPv6 fc00::/7 和 fe80::/10）。 */
    static boolean allowedPeer(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        if (a instanceof Inet6Address) {
            byte[] b = a.getAddress();
            if ((b[0] & 0xfe) == 0xfc) return true;
            // IPv4 映射地址 ::ffff:a.b.c.d
            boolean mapped = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) { mapped = false; break; }
            if (mapped && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                try {
                    return allowedPeer(InetAddress.getByAddress(new byte[]{b[12], b[13], b[14], b[15]}));
                } catch (IOException e) {
                    return false;
                }
            }
        }
        return false;
    }

    /** 防 DNS 重绑定：Host 只能是 IP、localhost 或 .local 主机名。 */
    static boolean allowedHost(String host) {
        if (host == null) return true; // HTTP/1.0 客户端可能不带
        String h = host.trim().toLowerCase(Locale.US);
        if (h.startsWith("[")) return true; // IPv6 字面量
        int colon = h.lastIndexOf(':');
        if (colon >= 0) h = h.substring(0, colon);
        return h.matches("\\d{1,3}(\\.\\d{1,3}){3}") || h.equals("localhost") || h.endsWith(".local");
    }

    private void serve(Socket c) {
        try {
            c.setSoTimeout(15000);
            InputStream in = c.getInputStream();
            Response r;
            try {
                Request req = read(in);
                r = api.handle(req);
            } catch (LanApi.ApiError e) {
                r = e.toResponse();
            } catch (Exception e) {
                r = new LanApi.ApiError(500, "internal", null, String.valueOf(e)).toResponse();
            }
            write(c.getOutputStream(), r);
        } catch (IOException ignored) {
        } finally {
            closeQuietly(c);
        }
    }

    private static Request read(InputStream in) throws IOException, LanApi.ApiError {
        int[] budget = {MAX_HEADER};
        String line = readLine(in, budget);
        if (line == null) throw new IOException("empty request");
        String[] parts = line.split(" ");
        if (parts.length < 2) throw new LanApi.ApiError(400, "bad_request", null, "malformed request line");
        Request r = new Request();
        r.method = parts[0].toUpperCase(Locale.US);
        String target = parts[1];
        int q = target.indexOf('?');
        r.path = q >= 0 ? target.substring(0, q) : target;
        if (q >= 0) parseQuery(target.substring(q + 1), r.query);
        while (true) {
            String h = readLine(in, budget);
            if (h == null || h.isEmpty()) break;
            int colon = h.indexOf(':');
            if (colon > 0) {
                r.headers.put(h.substring(0, colon).trim().toLowerCase(Locale.US), h.substring(colon + 1).trim());
            }
        }
        String len = r.headers.get("content-length");
        if (r.headers.containsKey("transfer-encoding")) {
            throw new LanApi.ApiError(400, "bad_request", null, "chunked bodies are not supported; send Content-Length");
        }
        if (len != null) {
            int n;
            try {
                n = Integer.parseInt(len.trim());
            } catch (NumberFormatException e) {
                throw new LanApi.ApiError(400, "bad_request", null, "bad Content-Length");
            }
            if (n > MAX_BODY) throw new LanApi.ApiError(413, "too_large", null, "body is larger than 64 KB");
            byte[] body = new byte[Math.max(0, n)];
            int off = 0;
            while (off < body.length) {
                int k = in.read(body, off, body.length - off);
                if (k < 0) throw new IOException("body truncated");
                off += k;
            }
            r.body = new String(body, UTF8);
        }
        return r;
    }

    private static String readLine(InputStream in, int[] budget) throws IOException, LanApi.ApiError {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        while (true) {
            int b = in.read();
            if (b < 0) return buf.size() == 0 ? null : buf.toString("ISO-8859-1");
            if (--budget[0] < 0) throw new LanApi.ApiError(413, "too_large", null, "headers are too large");
            if (b == '\n') break;
            if (b != '\r') buf.write(b);
        }
        // 请求行和头里的非 ASCII 字符按 UTF-8 解释
        return new String(buf.toByteArray(), UTF8);
    }

    private static void parseQuery(String s, Map<String, String> out) {
        for (String kv : s.split("&")) {
            if (kv.isEmpty()) continue;
            int eq = kv.indexOf('=');
            try {
                String k = java.net.URLDecoder.decode(eq >= 0 ? kv.substring(0, eq) : kv, "UTF-8");
                String v = eq >= 0 ? java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8") : "";
                out.put(k, v);
            } catch (Exception ignored) {
            }
        }
    }

    private static void write(OutputStream out, Response r) throws IOException {
        byte[] body = r.body == null ? new byte[0] : (r.body.toString() + "\n").getBytes(UTF8);
        String head = "HTTP/1.1 " + r.status + " " + reason(r.status) + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(LATIN1));
        out.write(body);
        out.flush();
    }

    private static String reason(int s) {
        switch (s) {
            case 200: return "OK";
            case 400: return "Bad Request";
            case 401: return "Unauthorized";
            case 403: return "Forbidden";
            case 404: return "Not Found";
            case 405: return "Method Not Allowed";
            case 409: return "Conflict";
            case 413: return "Payload Too Large";
            case 415: return "Unsupported Media Type";
            case 429: return "Too Many Requests";
            case 502: return "Bad Gateway";
            case 503: return "Service Unavailable";
            case 504: return "Gateway Timeout";
            default: return "Internal Server Error";
        }
    }

    private static void closeQuietly(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
        }
    }
}

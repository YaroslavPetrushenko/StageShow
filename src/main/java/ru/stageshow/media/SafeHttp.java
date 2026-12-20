package ru.stageshow.media;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Скачивание по ссылке игрока без доступа во внутреннюю сеть.
 * Имя хоста разрешается один раз, адреса проверяются, и соединение идёт именно на проверенный адрес:
 * подмена DNS между проверкой и подключением ничего не даёт.
 */
final class SafeHttp {

    private static final int MAX_HEADER = 16 * 1024;

    private SafeHttp() {}

    record Response(int status, Map<String, String> headers, InputStream body, Socket socket) implements Closeable {
        String header(String name) { return headers.get(name.toLowerCase(Locale.ROOT)); }

        long contentLength() {
            try {
                String v = header("content-length");
                return v == null ? -1 : Long.parseLong(v.trim());
            } catch (NumberFormatException e) {
                return -1;
            }
        }

        @Override
        public void close() throws IOException { socket.close(); }
    }

    /** true - адрес не из публичного интернета, подключаться к нему нельзя. */
    static boolean isBlocked(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isMulticastAddress())
            return true;
        byte[] b = a.getAddress();
        int b0 = b[0] & 255, b1 = b[1] & 255, b2 = b[2] & 255;
        if (a instanceof Inet4Address) {
            return b0 == 0                                   // "эта сеть"
                    || (b0 == 100 && b1 >= 64 && b1 <= 127)  // CGNAT, внутренние сети хостингов и VPN
                    || (b0 == 192 && b1 == 0 && b2 == 0)     // служебные назначения
                    || (b0 == 198 && (b1 == 18 || b1 == 19)) // тестовые стенды
                    || b0 >= 240;                            // зарезервировано и broadcast
        }
        // IPv6: разрешён только глобальный диапазон 2000::/3 (отсекает fc00::/7, NAT64 и прочее)
        if ((b0 & 0xE0) != 0x20) return true;
        return b0 == 0x20 && (b1 == 0x02                     // 6to4: внутри может быть частный IPv4
                || (b1 == 0x01 && b2 == 0 && (b[3] & 255) == 0)); // Teredo
    }

    static InetAddress[] resolveAllowed(String host) throws IOException {
        InetAddress[] all = InetAddress.getAllByName(host);
        for (InetAddress a : all) if (isBlocked(a)) throw new IOException("address not allowed");
        return all;
    }

    static Response get(URL url) throws IOException {
        String protocol = url.getProtocol().toLowerCase(Locale.ROOT);
        if (!protocol.equals("http") && !protocol.equals("https")) throw new IOException("http or https link required");
        if (url.getHost().isEmpty()) throw new IOException("invalid link");
        return request(url, List.of(resolveAllowed(url.getHost())));
    }

    /** Сам запрос к уже проверенным адресам. */
    static Response request(URL url, List<InetAddress> addresses) throws IOException {
        boolean tls = url.getProtocol().equalsIgnoreCase("https");
        String host = url.getHost();
        int port = url.getPort() >= 0 ? url.getPort() : url.getDefaultPort();
        String file = url.getFile().isEmpty() ? "/" : url.getFile();
        if (!file.startsWith("/")) file = "/" + file;
        if (!isCleanToken(file) || !isCleanToken(host)) throw new IOException("invalid link");

        Socket socket = connect(addresses, port);
        try {
            socket.setSoTimeout(30_000);
            if (tls) {
                String name = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(socket, name, port, true);
                SSLParameters params = ssl.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS"); // сертификат должен соответствовать имени хоста
                if (!name.contains(":") && !name.matches("[0-9.]+")) params.setServerNames(List.of(new SNIHostName(name)));
                ssl.setSSLParameters(params);
                ssl.startHandshake();
                socket = ssl;
            }
            String hostHeader = port == url.getDefaultPort() ? host : host + ":" + port;
            // HTTP/1.0: сервер не имеет права отвечать по частям (chunked)
            String req = "GET " + file + " HTTP/1.0\r\nHost: " + hostHeader
                    + "\r\nUser-Agent: StageShow\r\nAccept: */*\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(req.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();

            InputStream in = new BufferedInputStream(socket.getInputStream(), 1 << 16);
            String[] lines = readHead(in).split("\r?\n");
            String[] status = lines[0].split(" ", 3);
            if (status.length < 2 || !status[0].startsWith("HTTP/")) throw new IOException("invalid server response");
            int code;
            try { code = Integer.parseInt(status[1]); } catch (NumberFormatException e) { throw new IOException("invalid server response"); }
            Map<String, String> headers = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                int c = lines[i].indexOf(':');
                if (c > 0) headers.putIfAbsent(lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT), lines[i].substring(c + 1).trim());
            }
            if (headers.getOrDefault("transfer-encoding", "").toLowerCase(Locale.ROOT).contains("chunked"))
                throw new IOException("server responded in an unsupported format");
            return new Response(code, headers, in, socket);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    private static boolean isCleanToken(String s) {
        return s.chars().allMatch(c -> c > 0x20 && c < 0x7F);
    }

    private static Socket connect(List<InetAddress> addresses, int port) throws IOException {
        IOException last = new IOException("could not connect");
        for (InetAddress a : addresses) {
            Socket s = new Socket(java.net.Proxy.NO_PROXY);
            try {
                s.connect(new InetSocketAddress(a, port), 10_000);
                return s;
            } catch (IOException e) {
                s.close();
                last = e;
            }
        }
        throw last;
    }

    private static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        long deadline = System.nanoTime() + 60_000_000_000L;
        int b, newlines = 0;
        while ((b = in.read()) >= 0) {
            head.write(b);
            if (b == '\n') {
                if (++newlines == 2) return head.toString(StandardCharsets.ISO_8859_1);
            } else if (b != '\r') {
                newlines = 0;
            }
            if (head.size() > MAX_HEADER || System.nanoTime() > deadline) break;
        }
        throw new IOException("invalid server response");
    }
}

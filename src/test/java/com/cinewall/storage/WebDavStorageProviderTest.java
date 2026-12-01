package com.cinewall.storage;

import com.cinewall.config.AppProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用一个假 WebDAV 服务器验证：PROPFIND 解析、中文路径编码、BFS 遍历。
 * 不依赖 OpenList，也不需要网络。
 */
class WebDavStorageProviderTest {

    private static HttpServer server;
    private static String baseUrl;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/dav", WebDavStorageProviderTest::handle);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/dav";
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Test
    void listsVideosAndSkipsOtherFiles() {
        WebDavStorageProvider provider = provider();
        List<RemoteFile> videos = provider.listVideos();

        assertEquals(1, videos.size(), "只应识别出 1 个视频文件");
        RemoteFile file = videos.get(0);
        assertEquals("流浪地球2.2023.mkv", file.name());
        assertEquals("/电影/流浪地球2.2023.mkv", file.path());
        assertEquals(1024L, file.size());
    }

    @Test
    void resolvesWithAuthorizationHeaderAndEncodedUrl() {
        WebDavStorageProvider provider = provider();
        PlayTarget target = provider.resolve("/电影/流浪地球2.2023.mkv");

        assertTrue(target.url().startsWith(baseUrl), "URL 应基于配置的 WebDAV 地址");
        assertTrue(target.url().contains("%E7%94%B5%E5%BD%B1"), "中文目录应被百分号编码: " + target.url());
        assertFalse(target.directPlay(), "带 Basic 认证的地址浏览器播不了，必须走后端代理");
        assertTrue(target.headers().getOrDefault("Authorization", "").startsWith("Basic "));
    }

    private static WebDavStorageProvider provider() {
        AppProperties props = new AppProperties(
                "./sample-media", "./data", 0,
                List.of("mp4", "mkv", "avi"),
                new AppProperties.Tmdb("", "https://api.themoviedb.org/3",
                        "https://image.tmdb.org/t/p/w500", "https://image.tmdb.org/t/p/w780",
                        "zh-CN", "", 0),
                new AppProperties.Storage("webdav"),
                new AppProperties.Webdav(baseUrl, "admin", "secret"),
                new AppProperties.Filter(false, 0, List.of(), List.of()),
                new AppProperties.Scan(""),
                new AppProperties.Player(false, "mpv", ""),
                new AppProperties.Ai(false, "api", "", "", "", 0));
        return new WebDavStorageProvider(props);
    }

    // ------------------------------------------------------------ 假服务器

    private static void handle(HttpExchange exchange) throws IOException {
        String path = URLDecoder.decode(exchange.getRequestURI().getPath(), StandardCharsets.UTF_8);
        if ("GET".equals(exchange.getRequestMethod())) {
            byte[] body = new byte[1024];
            exchange.getResponseHeaders().add("Content-Type", "video/x-matroska");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
            return;
        }

        String xml = switch (normalize(path)) {
            case "/dav" -> multistatus(
                    entry("/dav/", true, 0),
                    entry("/dav/%E7%94%B5%E5%BD%B1/", true, 0));
            case "/dav/电影" -> multistatus(
                    entry("/dav/%E7%94%B5%E5%BD%B1/", true, 0),
                    entry("/dav/%E7%94%B5%E5%BD%B1/%E6%B5%81%E6%B5%AA%E5%9C%B0%E7%90%832.2023.mkv", false, 1024),
                    entry("/dav/%E7%94%B5%E5%BD%B1/readme.txt", false, 12));
            default -> multistatus();
        };

        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/xml; charset=utf-8");
        exchange.sendResponseHeaders(207, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static String normalize(String path) {
        String p = path;
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    private static String multistatus(String... entries) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<D:multistatus xmlns:D=\"DAV:\">"
                + String.join("", entries)
                + "</D:multistatus>";
    }

    private static String entry(String href, boolean collection, long size) {
        String resourceType = collection ? "<D:collection/>" : "";
        String contentLength = collection ? "" : "<D:getcontentlength>" + size + "</D:getcontentlength>";
        return "<D:response><D:href>" + href + "</D:href><D:propstat><D:prop>"
                + "<D:resourcetype>" + resourceType + "</D:resourcetype>"
                + contentLength
                + "<D:getlastmodified>Wed, 01 Jan 2025 00:00:00 GMT</D:getlastmodified>"
                + "</D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response>";
    }
}

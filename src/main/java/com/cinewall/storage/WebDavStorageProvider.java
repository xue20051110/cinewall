package com.cinewall.storage;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * OpenList 的 WebDAV 实现。
 *
 * <p>只做三件事：PROPFIND 列目录、PROPFIND 查单文件、拼一个带 Basic 认证的播放地址。
 * 夸克/阿里/115 的差异全部由 OpenList 吸收，这里看不到。
 */
@Component
@ConditionalOnProperty(prefix = "cinewall.storage", name = "type", havingValue = "webdav")
public class WebDavStorageProvider implements StorageProvider {

    private static final Logger log = LoggerFactory.getLogger(WebDavStorageProvider.class);

    private static final String PROPFIND_BODY = """
            <?xml version="1.0" encoding="utf-8" ?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:getcontentlength/>
                <d:getlastmodified/>
                <d:resourcetype/>
              </d:prop>
            </d:propfind>
            """;

    /** 防止网盘目录异常导致无限递归 */
    private static final int MAX_DIRECTORIES = 3000;
    private static final int MAX_FILES = 50000;

    private final AppProperties props;
    private final String base;
    private final String basePath;
    private final String authorization;
    private final HttpClient http;

    public WebDavStorageProvider(AppProperties props) {
        this.props = props;
        AppProperties.Webdav cfg = props.webdav();
        this.base = normalizeBase(cfg.url());
        // DAV 返回的 href 解码后是中文，这里也必须用解码形式比较前缀
        this.basePath = URLDecoder.decode(URI.create(this.base).getRawPath().replace("+", "%2B"),
                StandardCharsets.UTF_8);
        String password = cfg.password() == null ? "" : cfg.password();
        String user = cfg.username() == null ? "" : cfg.username();
        this.authorization = "Basic " + Base64.getEncoder()
                .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        log.info("WebDAV base={} basePath={}", this.base, this.basePath);
    }

    @Override
    public String id() {
        return "webdav";
    }

    @Override
    public String label() {
        return "网盘（WebDAV）";
    }

    @Override
    public boolean available() {
        return propfind("/", 0) != null;
    }

    @Override
    public List<RemoteFile> listVideos() {
        List<RemoteFile> out = new ArrayList<>();
        Deque<String> pending = new ArrayDeque<>();
        pending.add("/");
        int visited = 0;

        while (!pending.isEmpty() && visited++ < MAX_DIRECTORIES) {
            String dir = pending.poll();
            List<DavEntry> entries = propfind(dir, 1);
            if (entries == null) {
                continue;
            }
            for (DavEntry entry : entries) {
                if (entry.path().equals(dir)) {
                    continue;
                }
                if (entry.directory()) {
                    // 整棵跳过（我的备份 / 文件还原 / 夸克云解压 等），否则会爬进微信备份几万个小文件
                    if (!props.filter().skips(fileName(entry.path()))) {
                        pending.add(entry.path());
                    }
                } else if (isVideo(entry.path())) {
                    out.add(new RemoteFile(entry.path(), fileName(entry.path()),
                            entry.size(), entry.modifiedAt()));
                }
                if (out.size() >= MAX_FILES) {
                    return out;
                }
            }
        }
        log.info("webdav listed {} video files under {}", out.size(), base);
        return out;
    }

    @Override
    public Optional<RemoteFile> stat(String path) {
        List<DavEntry> entries = propfind(path, 0);
        if (entries == null || entries.isEmpty()) {
            return Optional.empty();
        }
        DavEntry entry = entries.get(0);
        if (entry.directory()) {
            return Optional.empty();
        }
        return Optional.of(new RemoteFile(path, fileName(path), entry.size(), entry.modifiedAt()));
    }

    @Override
    public PlayTarget resolve(String path) {
        // 地址需要 Basic 认证，浏览器 <video> 设不了请求头，所以 directPlay=false，由后端代理
        return new PlayTarget(urlOf(path), Map.of("Authorization", authorization), false, null);
    }

    @Override
    public String mountName() {
        if (basePath == null || basePath.isBlank()) {
            return null;
        }
        String path = basePath.endsWith("/") ? basePath.substring(0, basePath.length() - 1) : basePath;
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        // 挂在 /dav 根本身时没有名字，返回 null
        return name.isBlank() || "dav".equals(name) ? null : name;
    }

    /**
     * OpenList 的网页界面里，/dav/夸克/xxx 对应 /夸克/xxx。
     * 这里返回"所在目录"的地址，方便用户点过去看文件。
     */
    @Override
    public String openUrl(String path) {
        try {
            URI baseUri = URI.create(base);
            String origin = baseUri.getScheme() + "://" + baseUri.getRawAuthority();
            String uiBase = basePath.startsWith("/dav") ? basePath.substring(4) : basePath;
            // 挂载目录名可能是中文（/夸克），统一百分号编码，避免 URL 里出现原始汉字
            uiBase = encodePath(uiBase);
            String parent = path;
            int slash = parent.lastIndexOf('/');
            if (slash > 0) {
                parent = parent.substring(0, slash);
            } else {
                parent = "/";
            }
            return origin + uiBase + encodePath(parent) + "/";
        } catch (Exception e) {
            log.warn("生成 openUrl 失败: {}", path);
            return null;
        }
    }

    // ---------------------------------------------------------------- WebDAV

    private List<DavEntry> propfind(String path, int depth) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(urlOf(path)))
                .method("PROPFIND", HttpRequest.BodyPublishers.ofString(PROPFIND_BODY, StandardCharsets.UTF_8))
                .header("Depth", String.valueOf(depth))
                .header("Content-Type", "application/xml; charset=utf-8")
                .header("Authorization", authorization)
                .timeout(Duration.ofSeconds(30))
                .build();
        try {
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            log.debug("PROPFIND {} depth={} -> HTTP {} ({} bytes)", path, depth,
                    response.statusCode(), response.body().length);
            if (response.statusCode() >= 400) {
                log.warn("webdav PROPFIND {} -> HTTP {}", path, response.statusCode());
                return null;
            }
            return parse(new String(response.body(), StandardCharsets.UTF_8), path);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.warn("webdav PROPFIND {} failed", path, e);
            return null;
        }
    }

    private List<DavEntry> parse(String xml, String requestPath) {
        List<DavEntry> out = new ArrayList<>();
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setExpandEntityReferences(false);
            Document document = factory.newDocumentBuilder()
                    .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

            NodeList responses = document.getElementsByTagNameNS("DAV:", "response");
            for (int i = 0; i < responses.getLength(); i++) {
                Element response = (Element) responses.item(i);
                String href = firstText(response, "DAV:", "href");
                if (href == null) {
                    continue;
                }
                Element prop = findOkProp(response);
                if (prop == null) {
                    continue;
                }
                boolean directory = hasCollection(prop);
                long size = parseLong(firstText(prop, "DAV:", "getcontentlength"));
                long modified = parseDate(firstText(prop, "DAV:", "getlastmodified"));
                out.add(new DavEntry(toPath(href), directory, size, modified));
            }
        } catch (Exception e) {
            log.warn("webdav XML parse failed: {}", e.getMessage());
        }
        log.debug("PROPFIND {} parsed {} entries: {}", requestPath, out.size(),
                out.stream().map(DavEntry::path).limit(5).toList());
        return out;
    }

    private Element findOkProp(Element response) {
        NodeList propstats = response.getElementsByTagNameNS("DAV:", "propstat");
        Element fallback = null;
        for (int i = 0; i < propstats.getLength(); i++) {
            Element propstat = (Element) propstats.item(i);
            Element prop = firstChild(propstat, "DAV:", "prop");
            if (prop == null) {
                continue;
            }
            if (fallback == null) {
                fallback = prop;
            }
            String status = firstText(propstat, "DAV:", "status");
            if (status != null && status.contains(" 200 ")) {
                return prop;
            }
        }
        return fallback;
    }

    private boolean hasCollection(Element prop) {
        Element resourceType = firstChild(prop, "DAV:", "resourcetype");
        return resourceType != null && firstChild(resourceType, "DAV:", "collection") != null;
    }

    private String urlOf(String path) {
        return base + encodePath(path);
    }

    /**
     * 规范化 base：允许用户在配置里直接写中文路径（http://host/dav/夸克），
     * 也允许写已经编码过的路径。统一成"path 部分是合法百分号编码"的形式，
     * 否则 {@link URI#create(String)} 会直接抛异常。
     */
    private static String normalizeBase(String rawUrl) {
        String url = rawUrl == null ? "" : rawUrl.trim();
        int schemeEnd = url.indexOf("://");
        int pathStart = schemeEnd < 0 ? -1 : url.indexOf('/', schemeEnd + 3);
        String origin = pathStart < 0 ? url : url.substring(0, pathStart);
        String path = pathStart < 0 ? "" : url.substring(pathStart);
        if (path.isEmpty()) {
            return origin;
        }
        // 含 % 视为已编码，原样使用；否则逐段编码
        String encoded = path.contains("%") ? path : encodePath(path);
        while (encoded.length() > 1 && encoded.endsWith("/")) {
            encoded = encoded.substring(0, encoded.length() - 1);
        }
        return origin + encoded;
    }

    private static String encodePath(String path) {
        StringBuilder sb = new StringBuilder();
        for (String segment : path.split("/")) {
            if (segment.isEmpty()) {
                continue;
            }
            sb.append('/').append(URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.isEmpty() ? "/" : sb.toString();
    }

    private String toPath(String href) {
        String decoded;
        try {
            // URLDecoder 会把 '+' 当成空格，但 URL 路径里的 '+' 就是加号本身
            // （"国英多音轨+中文字幕" 这种目录名会被解成空格，后续 PROPFIND 直接 404）
            decoded = URLDecoder.decode(href.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (Exception e) {
            decoded = href;
        }
        String path = decoded;
        if (path.startsWith("http://") || path.startsWith("https://")) {
            try {
                path = URI.create(path).getPath();
            } catch (Exception ignored) {
                // 保持原样
            }
        }
        if (basePath != null && !basePath.isEmpty() && path.startsWith(basePath)) {
            path = path.substring(basePath.length());
        }
        if (path.isEmpty()) {
            path = "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }

    private static String firstText(Element parent, String ns, String local) {
        Element element = firstChild(parent, ns, local);
        return element == null ? null : element.getTextContent().trim();
    }

    private static Element firstChild(Element parent, String ns, String local) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (node.getNodeType() == Node.ELEMENT_NODE
                    && ns.equals(node.getNamespaceURI())
                    && local.equals(node.getLocalName())) {
                return (Element) node;
            }
        }
        return null;
    }

    private static long parseLong(String raw) {
        try {
            return raw == null ? 0 : Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String fileName(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private boolean isVideo(String path) {
        String name = fileName(path).toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 && props.videoExtensions().contains(name.substring(dot + 1));
    }

    private record DavEntry(String path, boolean directory, long size, long modifiedAt) {
    }
}
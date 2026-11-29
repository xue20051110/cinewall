package com.cinewall.metadata;

import com.cinewall.config.AppProperties;
import com.cinewall.library.MediaItem;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 海报：优先从 TMDB 下载到本地缓存；没有就生成一张渐变 SVG 占位图。
 *
 * <p>为什么必须本地缓存：影视墙一次要加载几十张图，直连 image.tmdb.org 在国内会卡到没法看。
 */
@Service
public class PosterService {

    private static final Logger log = LoggerFactory.getLogger(PosterService.class);
    private static final Pattern XML_UNSAFE = Pattern.compile("[<>&\"']");

    private final AppProperties props;
    private final Path dir;
    private final RestClient http;

    public PosterService(AppProperties props) {
        this.props = props;
        this.dir = Path.of(props.dataDir(), "posters").toAbsolutePath().normalize();
        this.http = RestClient.builder()
                .requestFactory(HttpClients.requestFactory(props.tmdb(), 5_000, 15_000))
                .build();
    }

    @PostConstruct
    void init() throws IOException {
        Files.createDirectories(dir);
    }

    /**
     * 保证条目有海报，返回本地文件名（不含目录）。失败时返回 null，前端显示占位块。
     */
    public String ensure(MediaItem item) {
        try {
            if (item.getPosterFile() != null && Files.exists(dir.resolve(item.getPosterFile()))) {
                return item.getPosterFile();
            }
            String file = null;
            if (props.tmdb().enabled() && item.getTmdbPosterPath() != null) {
                file = download(item);
            }
            if (file == null) {
                file = generateSvg(item);
            }
            return file;
        } catch (Exception e) {
            log.warn("poster generation failed for [{}]: {}", item.getTitle(), e.getMessage());
            return null;
        }
    }

    private String download(MediaItem item) {
        String relative = item.getTmdbPosterPath();
        String url = props.tmdb().imageBaseUrl() + (relative.startsWith("/") ? relative : "/" + relative);
        String fileName = "tmdb-" + item.getId() + ".jpg";
        try {
            byte[] bytes = http.get().uri(url).retrieve().body(byte[].class);
            if (bytes == null || bytes.length < 512) {
                return null;
            }
            Files.write(dir.resolve(fileName), bytes);
            return fileName;
        } catch (Exception e) {
            log.warn("poster download failed: {} ({})", url, e.getMessage());
            return null;
        }
    }

    /**
     * 横版剧照：首页大图用。没有 TMDB 资源时生成一张 16:9 渐变占位图。
     */
    public String ensureBackdrop(MediaItem item) {
        try {
            if (item.getBackdropFile() != null && Files.exists(dir.resolve(item.getBackdropFile()))) {
                return item.getBackdropFile();
            }
            String file = null;
            if (props.tmdb().enabled() && item.getTmdbBackdropPath() != null) {
                file = downloadBackdrop(item);
            }
            if (file == null) {
                file = generateBackdropSvg(item);
            }
            return file;
        } catch (Exception e) {
            log.warn("backdrop generation failed for [{}]: {}", item.getTitle(), e.getMessage());
            return null;
        }
    }

    private String downloadBackdrop(MediaItem item) {
        String relative = item.getTmdbBackdropPath();
        String url = props.tmdb().backdropBaseUrl() + (relative.startsWith("/") ? relative : "/" + relative);
        String fileName = "backdrop-" + item.getId() + ".jpg";
        try {
            byte[] bytes = http.get().uri(url).retrieve().body(byte[].class);
            if (bytes == null || bytes.length < 512) {
                return null;
            }
            Files.write(dir.resolve(fileName), bytes);
            return fileName;
        } catch (Exception e) {
            log.warn("backdrop download failed: {} ({})", url, e.getMessage());
            return null;
        }
    }

    private String generateBackdropSvg(MediaItem item) throws IOException {
        String fileName = "backdrop-" + item.getId() + ".svg";
        int hue = Math.floorMod(Objects.hashCode(item.getTitle() + ":bd:" + item.getId()), 360);
        String top = "hsl(" + hue + ", 38%, 22%)";
        String bottom = "hsl(" + ((hue + 30) % 360) + ", 46%, 8%)";

        StringBuilder svg = new StringBuilder(1024);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1280\" height=\"720\" viewBox=\"0 0 1280 720\">");
        svg.append("<defs><linearGradient id=\"bg\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\">")
                .append("<stop offset=\"0%\" stop-color=\"").append(top).append("\"/>")
                .append("<stop offset=\"100%\" stop-color=\"").append(bottom).append("\"/>")
                .append("</linearGradient></defs>");
        svg.append("<rect width=\"1280\" height=\"720\" fill=\"url(#bg)\"/>");
        svg.append("<circle cx=\"1050\" cy=\"180\" r=\"260\" fill=\"rgba(255,255,255,0.04)\"/>");
        svg.append("<text x=\"72\" y=\"600\" font-family=\"Segoe UI, Microsoft YaHei, sans-serif\"")
                .append(" font-size=\"56\" font-weight=\"700\" fill=\"#ffffff\">")
                .append(escape(item.getTitle())).append("</text>");
        String footer = item.getReleaseYear() == null ? "本地资源" : item.getReleaseYear() + " · 本地资源";
        svg.append("<text x=\"72\" y=\"648\" font-family=\"Segoe UI, Microsoft YaHei, sans-serif\"")
                .append(" font-size=\"24\" fill=\"rgba(255,255,255,0.55)\">")
                .append(escape(footer)).append("</text>");
        svg.append("</svg>");

        Files.writeString(dir.resolve(fileName), svg.toString(), StandardCharsets.UTF_8);
        return fileName;
    }

    private String generateSvg(MediaItem item) throws IOException {
        String fileName = "local-" + item.getId() + ".svg";
        int hue = Math.floorMod(Objects.hashCode(item.getTitle() + ":" + item.getId()), 360);
        String top = "hsl(" + hue + ", 42%, 24%)";
        String bottom = "hsl(" + ((hue + 38) % 360) + ", 52%, 9%)";

        List<String> lines = wrap(item.getTitle(), 18, 3);
        double baseY = 470;
        double lineHeight = 44;
        double startY = baseY - (lines.size() - 1) * lineHeight;

        StringBuilder svg = new StringBuilder(1024);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"400\" height=\"600\" viewBox=\"0 0 400 600\">");
        svg.append("<defs><linearGradient id=\"g\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\">")
                .append("<stop offset=\"0%\" stop-color=\"").append(top).append("\"/>")
                .append("<stop offset=\"100%\" stop-color=\"").append(bottom).append("\"/>")
                .append("</linearGradient></defs>");
        svg.append("<rect width=\"400\" height=\"600\" fill=\"url(#g)\"/>");
        svg.append("<circle cx=\"330\" cy=\"110\" r=\"130\" fill=\"rgba(255,255,255,0.04)\"/>");
        svg.append("<circle cx=\"60\" cy=\"540\" r=\"90\" fill=\"rgba(255,255,255,0.03)\"/>");
        svg.append("<rect x=\"32\" y=\"40\" width=\"44\" height=\"4\" rx=\"2\" fill=\"rgba(255,255,255,0.6)\"/>");

        for (int i = 0; i < lines.size(); i++) {
            svg.append("<text x=\"32\" y=\"").append(Math.round(startY + i * lineHeight))
                    .append("\" font-family=\"Segoe UI, Microsoft YaHei, PingFang SC, sans-serif\"")
                    .append(" font-size=\"34\" font-weight=\"700\" fill=\"#ffffff\">")
                    .append(escape(lines.get(i)))
                    .append("</text>");
        }

        String footer = item.getReleaseYear() == null ? "本地资源" : item.getReleaseYear() + " · 本地资源";
        svg.append("<text x=\"32\" y=\"556\" font-family=\"Segoe UI, Microsoft YaHei, sans-serif\"")
                .append(" font-size=\"16\" fill=\"rgba(255,255,255,0.55)\">")
                .append(escape(footer))
                .append("</text>");
        svg.append("</svg>");

        Files.writeString(dir.resolve(fileName), svg.toString(), StandardCharsets.UTF_8);
        return fileName;
    }

    /**
     * 按"显示宽度"折行：中文算 2，英文算 1。够用就行，别追求排版库。
     */
    private static List<String> wrap(String text, int maxUnits, int maxLines) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isBlank()) {
            lines.add("未知影片");
            return lines;
        }
        StringBuilder current = new StringBuilder();
        int units = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int w = c > 0x2E80 ? 2 : 1;
            if (units + w > maxUnits) {
                lines.add(current.toString());
                current.setLength(0);
                units = 0;
                if (lines.size() == maxLines - 1) {
                    // 最后一行：把剩下的都塞进去并截断
                    String rest = text.substring(i);
                    lines.add(rest.length() > maxUnits / 2 * 1 ? truncate(rest, maxUnits) : rest);
                    return lines;
                }
            }
            current.append(c);
            units += w;
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private static String truncate(String text, int maxUnits) {
        StringBuilder sb = new StringBuilder();
        int units = 0;
        for (char c : text.toCharArray()) {
            int w = c > 0x2E80 ? 2 : 1;
            if (units + w > maxUnits - 1) {
                sb.append('…');
                break;
            }
            sb.append(c);
            units += w;
        }
        return sb.toString();
    }

    private static String escape(String text) {
        return XML_UNSAFE.matcher(text).replaceAll(match -> switch (match.group()) {
            case "<" -> "&lt;";
            case ">" -> "&gt;";
            case "&" -> "&amp;";
            case "\"" -> "&quot;";
            default -> "&apos;";
        });
    }
}
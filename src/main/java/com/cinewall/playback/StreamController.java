package com.cinewall.playback;

import com.cinewall.library.MediaFile;
import com.cinewall.library.MediaFileRepository;
import com.cinewall.storage.PlayTarget;
import com.cinewall.storage.StorageProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * 播放：本地走零拷贝的文件流，网盘走后端代理转发。
 *
 * <p>为什么网盘必须代理：直链通常要带 Basic 认证或 UA/Referer，
 * 而浏览器 &lt;video&gt; 设不了请求头。代理也是最稳的做法（代价是流量过服务器）。
 */
@RestController
public class StreamController {

    private static final int BUFFER_SIZE = 64 * 1024;

    private final MediaFileRepository files;
    private final StorageProvider storage;
    private final ExternalPlayer player;
    private final com.cinewall.library.WatchHistoryService historyService;
    private final HttpClient remoteHttp;

    @org.springframework.beans.factory.annotation.Value("${server.port:8080}")
    private int serverPort;

    public StreamController(MediaFileRepository files, StorageProvider storage, ExternalPlayer player,
                            com.cinewall.library.WatchHistoryService historyService) {
        this.files = files;
        this.storage = storage;
        this.player = player;
        this.historyService = historyService;
        this.remoteHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    /**
     * 用本机播放器（mpv）打开某个文件。
     *
     * <p>只允许本机调用——这个接口会启动进程，暴露到公网等于给了别人执行命令的能力。
     */
    @org.springframework.web.bind.annotation.PostMapping("/api/play/{fileId}/external")
    public java.util.Map<String, Object> playExternal(
            @PathVariable Long fileId,
            jakarta.servlet.http.HttpServletRequest request) {
        if (!isLoopback(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只允许本机调用");
        }
        MediaFile file = files.findById(fileId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文件不存在"));
        String url = "http://127.0.0.1:" + serverPort + "/api/stream/" + fileId;
        Integer resume = historyService.resumeSeconds(fileId).orElse(null);
        player.open(url, file.getFileName(), resume);
        return java.util.Map.of(
                "ok", true,
                "player", player.commandLabel(),
                "resumeSeconds", resume == null ? 0 : resume,
                "fileName", file.getFileName());
    }

    private static boolean isLoopback(jakarta.servlet.http.HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote != null
                && (remote.equals("127.0.0.1") || remote.equals("0:0:0:0:0:0:0:1") || remote.equals("::1"));
    }

    @GetMapping("/api/stream/{fileId}")
    public ResponseEntity<StreamingResponseBody> stream(
            @PathVariable Long fileId,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {

        MediaFile mediaFile = files.findById(fileId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文件不存在"));
        PlayTarget target = storage.resolve(mediaFile.getPath());
        if (target.url().startsWith("file:")) {
            return local(mediaFile, rangeHeader);
        }
        return remote(target, mediaFile, rangeHeader);
    }

    // ---------------------------------------------------------------- 本地

    private ResponseEntity<StreamingResponseBody> local(MediaFile mediaFile, String rangeHeader) {
        Path path = Path.of(mediaFile.getPath());
        if (!Files.isReadable(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "源文件已被移动或删除");
        }
        long length;
        try {
            length = Files.size(path);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "读取文件大小失败");
        }

        long start = 0;
        long end = length - 1;
        boolean partial = false;

        if (rangeHeader != null && !rangeHeader.isBlank()) {
            try {
                List<HttpRange> ranges = HttpRange.parseRanges(rangeHeader);
                HttpRange range = ranges.getFirst();
                start = range.getRangeStart(length);
                end = range.getRangeEnd(length);
                if (start > end || start >= length) {
                    throw new IllegalArgumentException("unsatisfiable range");
                }
                partial = true;
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE,
                        "非法 Range: " + rangeHeader);
            }
        }

        long count = end - start + 1;
        long from = start;
        StreamingResponseBody body = outputStream -> writeRange(path, from, count, outputStream);

        var builder = ResponseEntity.status(partial ? HttpStatus.PARTIAL_CONTENT : HttpStatus.OK)
                .contentType(mediaType(path))
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .contentLength(count);
        if (partial) {
            builder.header(HttpHeaders.CONTENT_RANGE, "bytes %d-%d/%d".formatted(start, end, length));
        }
        return builder.body(body);
    }

    private static void writeRange(Path path, long start, long count, OutputStream outputStream) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            file.seek(start);
            byte[] buffer = new byte[BUFFER_SIZE];
            long remaining = count;
            while (remaining > 0) {
                int read = file.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                if (read < 0) {
                    break;
                }
                outputStream.write(buffer, 0, read);
                remaining -= read;
            }
            outputStream.flush();
        }
    }

    // ---------------------------------------------------------------- 网盘

    private ResponseEntity<StreamingResponseBody> remote(PlayTarget target, MediaFile mediaFile, String rangeHeader) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(target.url()))
                .GET()
                .timeout(Duration.ofSeconds(60));
        target.headers().forEach(request::header);
        if (rangeHeader != null && !rangeHeader.isBlank()) {
            request.header(HttpHeaders.RANGE, rangeHeader);
        }

        HttpResponse<InputStream> upstream;
        try {
            upstream = remoteHttp.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "请求被中断");
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "无法连接存储：" + e.getMessage());
        }

        if (upstream.statusCode() >= 400) {
            closeQuietly(upstream.body());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "存储返回 HTTP " + upstream.statusCode());
        }

        var headers = upstream.headers();
        MediaType contentType = headers.firstValue("content-type")
                .map(value -> {
                    try {
                        return MediaType.parseMediaType(value);
                    } catch (Exception e) {
                        return mediaType(Path.of(mediaFile.getFileName()));
                    }
                })
                .orElse(mediaType(Path.of(mediaFile.getFileName())));

        StreamingResponseBody body = outputStream -> {
            try (InputStream input = upstream.body()) {
                input.transferTo(outputStream);
                outputStream.flush();
            }
        };

        var response = ResponseEntity.status(upstream.statusCode())
                .contentType(contentType)
                .header(HttpHeaders.ACCEPT_RANGES, "bytes");

        headers.firstValueAsLong("content-length").ifPresent(response::contentLength);
        headers.firstValue("content-range").ifPresent(value -> response.header(HttpHeaders.CONTENT_RANGE, value));

        return response.body(body);
    }

    private static void closeQuietly(InputStream stream) {
        try {
            stream.close();
        } catch (IOException ignored) {
            // 忽略
        }
    }

    private static MediaType mediaType(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1);
        return switch (ext) {
            case "mp4", "m4v" -> MediaType.valueOf("video/mp4");
            case "webm" -> MediaType.valueOf("video/webm");
            case "mkv" -> MediaType.valueOf("video/x-matroska");
            case "avi" -> MediaType.valueOf("video/x-msvideo");
            case "mov" -> MediaType.valueOf("video/quicktime");
            case "ts", "m2ts" -> MediaType.valueOf("video/mp2t");
            case "flv" -> MediaType.valueOf("video/x-flv");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }
}
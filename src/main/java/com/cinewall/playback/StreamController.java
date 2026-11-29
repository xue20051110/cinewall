package com.cinewall.playback;

import com.cinewall.library.MediaFile;
import com.cinewall.library.MediaFileRepository;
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
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * 播放：M0 直接流本地文件，手写 Range 支持（拖动进度条必需）。
 *
 * <p>M1 换成网盘直链后，这里会变成两条路：
 * 302 跳转（原生播放器） / 代理转发（浏览器，需要注入 UA/Referer）。
 */
@RestController
public class StreamController {

    private static final int BUFFER_SIZE = 64 * 1024;

    private final MediaFileRepository files;

    public StreamController(MediaFileRepository files) {
        this.files = files;
    }

    @GetMapping("/api/stream/{fileId}")
    public ResponseEntity<StreamingResponseBody> stream(
            @PathVariable Long fileId,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader) {

        MediaFile mediaFile = files.findById(fileId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "文件不存在"));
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
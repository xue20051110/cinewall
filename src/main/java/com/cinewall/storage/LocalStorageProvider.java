package com.cinewall.storage;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 本地磁盘实现：就是 M0 原来那套 Files.walk，搬到这里而已。
 */
@Component
@ConditionalOnProperty(prefix = "cinewall.storage", name = "type", havingValue = "local", matchIfMissing = true)
public class LocalStorageProvider implements StorageProvider {

    private static final Logger log = LoggerFactory.getLogger(LocalStorageProvider.class);
    private static final int MAX_DEPTH = 8;

    private final AppProperties props;

    public LocalStorageProvider(AppProperties props) {
        this.props = props;
    }

    @Override
    public String id() {
        return "local";
    }

    @Override
    public String label() {
        return "本地目录";
    }

    @Override
    public boolean available() {
        return Files.isDirectory(root());
    }

    @Override
    public List<RemoteFile> listVideos() {
        Path root = root();
        if (!Files.isDirectory(root)) {
            log.warn("library root not found: {}", root);
            return List.of();
        }
        List<RemoteFile> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root, MAX_DEPTH)) {
            for (Path path : walk.filter(Files::isRegularFile).toList()) {
                if (!isVideo(path)) {
                    continue;
                }
                if (props.filter().skipsAnySegment(path.toString())) {
                    continue;
                }
                try {
                    out.add(new RemoteFile(path.toString(), path.getFileName().toString(),
                            Files.size(path), Files.getLastModifiedTime(path).toMillis()));
                } catch (IOException e) {
                    log.warn("stat failed: {} ({})", path, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("walk failed: {} ({})", root, e.getMessage());
        }
        return out;
    }

    @Override
    public Optional<RemoteFile> stat(String path) {
        Path file = Path.of(path);
        if (!Files.isReadable(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(new RemoteFile(path, file.getFileName().toString(),
                    Files.size(file), Files.getLastModifiedTime(file).toMillis()));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    @Override
    public PlayTarget resolve(String path) {
        return new PlayTarget(Path.of(path).toUri().toString(), Map.of(), true, null);
    }

    public Path root() {
        return Path.of(props.libraryRoot()).toAbsolutePath().normalize();
    }

    private boolean isVideo(Path path) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 && props.videoExtensions().contains(name.substring(dot + 1));
    }
}
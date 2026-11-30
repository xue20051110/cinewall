package com.cinewall.library;

import com.cinewall.config.AppProperties;
import com.cinewall.metadata.MetadataCandidate;
import com.cinewall.metadata.MetadataService;
import com.cinewall.metadata.PosterService;
import com.cinewall.scan.ContentGate;
import com.cinewall.scan.FileNameParser;
import com.cinewall.scan.FolderHints;
import com.cinewall.scan.ParsedName;
import com.cinewall.storage.RemoteFile;
import com.cinewall.storage.StorageProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * 扫描 + 入库 + 影视墙查询。
 */
@Service
public class LibraryService {

    private static final Logger log = LoggerFactory.getLogger(LibraryService.class);

    private final AppProperties props;
    private final MediaItemRepository items;
    private final MediaFileRepository files;
    private final MetadataService metadata;
    private final PosterService posters;
    private final StorageProvider storage;
    private final ContentGate gate;

    public LibraryService(AppProperties props,
                          MediaItemRepository items,
                          MediaFileRepository files,
                          MetadataService metadata,
                          PosterService posters,
                          StorageProvider storage,
                          ContentGate gate) {
        this.props = props;
        this.items = items;
        this.files = files;
        this.metadata = metadata;
        this.posters = posters;
        this.storage = storage;
        this.gate = gate;
    }

    public ScanResult scan() {
        return scan(false);
    }

    /**
     * @param reset true = 先清空已入库的条目再扫。切换存储来源（本地 ↔ 网盘）时必须用，
     *              否则同一个文件会有两条记录。
     */
    public ScanResult scan(boolean reset) {
        long started = System.currentTimeMillis();
        metadata.resetAiBudget();
        if (reset) {
            files.deleteAll();
            items.deleteAll();
            log.info("library reset: 已清空 media_item / media_file");
        }
        if (!storage.available()) {
            return new ScanResult(0, 0, 0, 0, 0, 0,
                    "存储不可用：" + storage.label() + "。检查 CINEWALL_LIBRARY_ROOT，或稍后接入网盘。");
        }

        List<RemoteFile> videos = storage.listVideos();

        long minBytes = Math.max(0, props.minFileSizeMb()) * 1024 * 1024;
        int scanned = 0;
        int added = 0;
        int updated = 0;
        int skipped = 0;
        int failed = 0;
        int unmatched = 0;
        int filtered = 0;

        for (RemoteFile video : videos) {
            scanned++;
            try {
                long size = video.size();
                long mtime = video.modifiedAt();
                if (size < minBytes) {
                    skipped++;
                    continue;
                }
                Optional<MediaFile> existing = files.findByPath(video.path());
                if (existing.isPresent()) {
                    MediaFile file = existing.get();
                    if (file.getSize() == size && file.getModifiedAt() == mtime) {
                        skipped++;
                    } else {
                        file.setSize(size);
                        file.setModifiedAt(mtime);
                        files.save(file);
                        updated++;
                    }
                    continue;
                }
                if (gate.enabled() && !gate.accept(video)) {
                    filtered++;
                    continue;
                }
                if (ingest(video.path(), video.name(), size, mtime) == MatchStatus.UNMATCHED) {
                    unmatched++;
                }
                added++;
            } catch (Exception e) {
                failed++;
                log.warn("ingest failed: {} ({})", video.path(), e.getMessage());
            }
        }

        StringBuilder message = new StringBuilder("扫描完成：新识别 ").append(added).append(" 个文件");
        if (failed > 0) {
            message.append("，失败 ").append(failed).append(" 个");
        }
        if (filtered > 0) {
            message.append("，跳过 ").append(filtered).append(" 个非影视文件");
        }
        if (unmatched > 0) {
            message.append("，").append(unmatched).append(" 个未匹配到元数据");
            if (unmatched == added && props.tmdb().enabled()) {
                message.append("（全部失败，大概率是 TMDB 网络不通，请配置 TMDB_PROXY_HOST / TMDB_PROXY_PORT）");
            }
        }

        return new ScanResult(scanned, added, updated, skipped, failed,
                System.currentTimeMillis() - started, message.toString());
    }

    private MatchStatus ingest(String path, String fileName, long size, long mtime) {
        ParsedName parsed = FileNameParser.parse(fileName);

        // 标题候选：文件名优先，其次由近到远的父目录（真实习惯：片名往往在路径上）
        List<String> candidates = new ArrayList<>();
        if (!FolderHints.isWeakTitle(parsed.title())) {
            candidates.add(parsed.title());
        }
        for (String hint : FolderHints.candidates(path)) {
            if (!candidates.contains(hint)) {
                candidates.add(hint);
            }
        }
        if (candidates.isEmpty()) {
            candidates.add(parsed.title());
        }

        ParsedName effective = new ParsedName(candidates.get(0), parsed.year(),
                parsed.season(), parsed.episode());
        MetadataService.MatchResult match = metadata.match(effective, candidates);
        MediaItem item = resolveItem(effective, match);

        MediaFile file = new MediaFile();
        file.setMediaItemId(item.getId());
        file.setPath(path);
        file.setFileName(fileName);
        file.setSize(size);
        file.setModifiedAt(mtime);
        file.setSeason(parsed.season());
        file.setEpisode(parsed.episode());
        files.save(file);

        if (item.getPosterFile() == null) {
            item.setPosterFile(posters.ensure(item));
            items.save(item);
        }
        if (item.getBackdropFile() == null) {
            item.setBackdropFile(posters.ensureBackdrop(item));
            items.save(item);
        }
        return match.status();
    }

    private MediaItem resolveItem(ParsedName parsed, MetadataService.MatchResult match) {
        MetadataCandidate candidate = match.candidate();
        boolean hasMetadata = candidate != null && candidate.externalId() != null;

        MediaType type = hasMetadata && candidate.type() != null
                ? candidate.type()
                : (parsed.isEpisode() ? MediaType.SHOW : MediaType.MOVIE);
        String title = hasMetadata && candidate.title() != null ? candidate.title() : parsed.title();
        Integer year = hasMetadata ? candidate.year() : parsed.year();

        MediaItem item = null;
        if (hasMetadata) {
            item = items.findByTmdbId(candidate.externalId()).orElse(null);
        }
        if (item == null && title != null) {
            // 同一部剧的多集要聚到同一个条目上，所以这里必须按（标题 + 年份 + 类型）回查
            item = year != null
                    ? items.findFirstByTitleAndReleaseYearAndType(title, year, type).orElse(null)
                    : items.findFirstByTitleAndType(title, type).orElse(null);
        }
        if (item == null) {
            item = new MediaItem(type, title);
        }

        if (hasMetadata) {
            item.setTmdbId(candidate.externalId());
            item.setTitle(candidate.title() != null ? candidate.title() : item.getTitle());
            item.setOriginalTitle(candidate.originalTitle());
            item.setReleaseYear(candidate.year());
            item.setOverview(candidate.overview());
            item.setRating(candidate.rating());
            item.setTmdbPosterPath(candidate.posterPath());
            item.setTmdbBackdropPath(candidate.backdropPath());
            item.setType(candidate.type());
        } else if (candidate != null) {
            item.setOverview(candidate.overview());
            if (candidate.year() != null) {
                item.setReleaseYear(candidate.year());
            }
        }

        item.setStatus(match.status());
        item.setConfidence(match.score());
        item.touch();
        return items.save(item);
    }

    public List<MediaCard> cards() {
        List<MediaItem> all = new ArrayList<>(items.findAll());
        all.sort(Comparator.comparing(MediaItem::getUpdatedAt).reversed());
        List<MediaCard> out = new ArrayList<>(all.size());
        for (MediaItem item : all) {
            long count = files.countByMediaItemId(item.getId());
            if (count == 0) {
                continue;
            }
            out.add(toCard(item, count));
        }
        return out;
    }

    public MediaDetail detail(Long id) {
        MediaItem item = items.findById(id)
                .orElseThrow(() -> new NoSuchElementException("媒体不存在：" + id));
        List<MediaFileDto> fileDtos = files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(id).stream()
                .map(f -> new MediaFileDto(f.getId(), f.getFileName(), f.getSeason(), f.getEpisode(),
                        f.getSize(), "/api/stream/" + f.getId()))
                .toList();
        return new MediaDetail(toCard(item, fileDtos.size()), item.getOriginalTitle(),
                item.getOverview(), fileDtos);
    }

    private MediaCard toCard(MediaItem item, long fileCount) {
        String subtitle = item.getType() == MediaType.SHOW
                ? "共 " + fileCount + " 集"
                : (item.getReleaseYear() == null ? "" : item.getReleaseYear() + " 年");
        String posterUrl = item.getPosterFile() == null ? null : "/posters/" + item.getPosterFile();
        String backdropUrl = item.getBackdropFile() == null ? null : "/posters/" + item.getBackdropFile();
        return new MediaCard(item.getId(), item.getTitle(), item.getReleaseYear(),
                item.getType().name(), posterUrl, backdropUrl, item.getRating(), fileCount,
                item.getStatus().name(), subtitle);
    }
}
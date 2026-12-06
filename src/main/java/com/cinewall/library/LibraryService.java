package com.cinewall.library;

import com.cinewall.config.AppProperties;
import com.cinewall.metadata.MetadataCandidate;
import com.cinewall.metadata.MetadataService;
import com.cinewall.metadata.PosterService;
import com.cinewall.scan.ContentGate;
import com.cinewall.scan.ExtrasFilter;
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
    private final ScanProgress progress;

    public LibraryService(AppProperties props,
                          MediaItemRepository items,
                          MediaFileRepository files,
                          MetadataService metadata,
                          PosterService posters,
                          StorageProvider storage,
                          ContentGate gate,
                          ScanProgress progress) {
        this.props = props;
        this.items = items;
        this.files = files;
        this.metadata = metadata;
        this.posters = posters;
        this.storage = storage;
        this.gate = gate;
        this.progress = progress;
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
        progress.startListing();
        runRefreshCommand();
        if (reset) {
            files.deleteAll();
            items.deleteAll();
            log.info("library reset: 已清空 media_item / media_file");
        }
        if (!storage.available()) {
            String reason = "存储不可用：" + storage.label() + "。检查 CINEWALL_LIBRARY_ROOT，或稍后接入网盘。";
            progress.fail(reason);
            return new ScanResult(0, 0, 0, 0, 0, 0, reason);
        }

        long listStart = System.currentTimeMillis();
        List<RemoteFile> videos = storage.listVideos();
        long listMs = System.currentTimeMillis() - listStart;
        log.info("遍历完成：{} 个文件，用时 {} 秒", videos.size(), listMs / 1000);
        progress.startMatching(videos.size());

        long minBytes = Math.max(0, props.minFileSizeMb()) * 1024 * 1024;
        int scanned = 0;
        int added = 0;
        int updated = 0;
        int skipped = 0;
        int failed = 0;
        int unmatched = 0;
        int filtered = 0;
        int extras = 0;

        List<Pending> pending = new ArrayList<>();
        for (RemoteFile video : videos) {
            scanned++;
            progress.tick();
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
                if (ExtrasFilter.isExtra(video.name(), video.path())) {
                    extras++;
                    continue;
                }
                if (gate.enabled() && !gate.accept(video)) {
                    filtered++;
                    continue;
                }
                Pending p = prepare(video);
                pending.add(p);
            } catch (Exception e) {
                failed++;
                log.warn("ingest failed: {} ({})", video.path(), e.getMessage());
            }
        }

        matchInParallel(pending);

        for (Pending p : pending) {
            try {
                MediaItem item = resolveItem(p.parsed, p.match, p.folderKey);
                attachFile(item, p.parsed, p.video.path(), p.video.name(),
                        p.video.size(), p.video.modifiedAt());
                added++;
                if (p.match.status() == MatchStatus.UNMATCHED) {
                    unmatched++;
                }
            } catch (Exception e) {
                failed++;
                log.warn("persist failed: {} ({})", p.video.path(), e.getMessage());
            }
        }

        int merged = mergeDuplicates();
        // 老数据里季号是空的（以前没从目录推断），增量扫描会跳过这些文件，
        // 所以这里按路径回填一次，不用整库重扫
        int seasonsFilled = backfillSeasons();
        // 增量扫描会跳过已入库文件，之前失败的条目永远没机会重试——这里补一刀
        int retried = retryUnmatched(40);
        fillPostersAsync();

        StringBuilder message = new StringBuilder("扫描完成：新识别 ").append(added).append(" 个文件");
        message.append("（遍历 ").append(listMs / 1000).append("s，识别 ")
                .append((System.currentTimeMillis() - started - listMs) / 1000).append("s）");
        if (retried > 0) {
            message.append("，重试识别 ").append(retried).append(" 条");
        }
        if (merged > 0) {
            message.append("，合并重复 ").append(merged).append(" 条");
        }
        if (failed > 0) {
            message.append("，失败 ").append(failed).append(" 个");
        }
        if (filtered > 0) {
            message.append("，跳过 ").append(filtered).append(" 个非影视文件");
        }
        if (extras > 0) {
            message.append("，忽略 ").append(extras).append(" 个花絮/特典");
        }
        if (unmatched > 0) {
            message.append("，").append(unmatched).append(" 个未匹配到元数据");
            if (unmatched == added && props.tmdb().enabled()) {
                message.append("（全部失败，大概率是 TMDB 网络不通，请配置 TMDB_PROXY_HOST / TMDB_PROXY_PORT）");
            }
        }

        progress.stats(added, filtered, failed, unmatched);
        progress.done(message.toString());
        return new ScanResult(scanned, added, updated, skipped, failed,
                System.currentTimeMillis() - started, message.toString());
    }

    /** 只对未匹配 / 明显可疑的条目重新跑一次识别，返回新识别成功的条数 */
    public int retryUnmatched(int limit) {
        metadata.clearCaches();
        int processed = 0;
        int matched = 0;
        for (MediaItem item : items.findAll()) {
            if (!needsRetry(item)) {
                continue;
            }
            if (processed >= limit) {
                break;
            }
            processed++;
            if (rematchOne(item)) {
                matched++;
            }
        }
        return matched;
    }

    /**
     * 需要重试的条目：没匹配上的，或者"匹配上了但明显是垃圾条目"的。
     *
     * <p>后者很常见：文件名精确命中 TMDB 里某个没有上映日期、没有海报的重复条目，
     * 状态是 MATCHED，但墙上就是一张空白卡。
     */
    private boolean needsRetry(MediaItem item) {
        if (item.getStatus() != MatchStatus.MATCHED) {
            return true;
        }
        return item.getReleaseYear() == null && item.getTmdbPosterPath() == null;
    }

    /** 单条重新识别（详情页的"重新识别"按钮） */
    public boolean rematchItem(Long id) {
        return rematchItem(id, null);
    }

    /**
     * 用指定的元数据候选直接写入条目（给 AI 片库管家用）。
     *
     * <p>和 {@link #rematchItem(Long, String)} 的区别：那个是按名字重新搜一遍，
     * 这个是我们已经拿到了具体候选（含 tmdbId），直接落库，不再做打分。
     */
    public boolean applyCandidate(Long itemId, com.cinewall.metadata.MetadataCandidate candidate) {
        if (itemId == null || candidate == null || candidate.externalId() == null) {
            return false;
        }
        MediaItem item = items.findById(itemId).orElse(null);
        if (item == null) {
            return false;
        }
        MetadataService.MatchResult match =
                new MetadataService.MatchResult(candidate, MatchStatus.MATCHED, 1.0);
        return applyMetadata(item, match);
    }

    /**
     * 该按哪些类型去搜。
     *
     * <p>文件里已经带 S01E01 / 第5集 这种集号时，它显然是剧集——只搜剧集，
     * 绝不再拿同名的电影来凑（"辐射" 会被认成 2022 年那部同名纪录片）。
     * 没有集号信息时才两种都试。
     */
    private List<MediaType> typesToTry(MediaItem item) {
        boolean hasEpisodes = files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId())
                .stream().anyMatch(f -> f.getEpisode() != null || f.getSeason() != null);
        if (hasEpisodes) {
            return List.of(MediaType.SHOW);
        }
        MediaType preferred = item.getType() == null ? MediaType.SHOW : item.getType();
        return List.of(preferred, preferred == MediaType.SHOW ? MediaType.MOVIE : MediaType.SHOW);
    }

    /**
     * 单条重新识别；给了 titles 就用用户输入的名字当首选候选，
     * 用户可以借此纠正那些"规则怎么都认不对"的片子。
     */
    public boolean rematchItem(Long id, String userTitle) {
        MediaItem item = items.findById(id).orElse(null);
        if (item == null) {
            return false;
        }
        metadata.clearCaches();

        if (userTitle != null && !userTitle.isBlank()) {
            String input = userTitle.trim();
            ParsedName parsed = FileNameParser.parse(input);
            List<String> candidates = new ArrayList<>();
            candidates.add(input);
            String titleOnly = parsed.title();
            if (titleOnly != null && !titleOnly.isBlank() && !"未知影片".equals(titleOnly)
                    && !candidates.contains(titleOnly)) {
                candidates.add(titleOnly);
            }
            for (MediaFile file : files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(id)) {
                if (file.getPath() != null) {
                    for (String hint : FolderHints.candidates(file.getPath())) {
                        if (!candidates.contains(hint)) {
                            candidates.add(hint);
                        }
                    }
                }
            }
            // 用户往往只输入片名，不知道它是电影还是剧集 —— 两种都试（有集号时只搜剧集）
            for (MediaType type : typesToTry(item)) {
                ParsedName effective = new ParsedName(input, parsed.year(),
                        type == MediaType.SHOW ? 1 : null,
                        type == MediaType.SHOW ? 1 : null);
                MetadataService.MatchResult match = metadata.match(effective, candidates);
                if (match.candidate() != null && match.status() != MatchStatus.UNMATCHED) {
                    return applyMetadata(item, match);
                }
            }
            return false;
        }
        return rematchOne(item);
    }

    private boolean rematchOne(MediaItem item) {
        try {
            List<String> candidates = new ArrayList<>();
            if (!FolderHints.isWeakTitle(item.getTitle())) {
                candidates.add(item.getTitle());
            }
            for (MediaFile file : files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId())) {
                if (file.getPath() == null) {
                    continue;
                }
                for (String hint : FolderHints.candidates(file.getPath())) {
                    if (!candidates.contains(hint)) {
                        candidates.add(hint);
                    }
                }
            }
            if (candidates.isEmpty()) {
                candidates.add(item.getTitle());
            }
            // 电影和剧集都试（有条目集号时只会搜剧集，见 typesToTry）
            for (MediaType type : typesToTry(item)) {
                ParsedName parsed = new ParsedName(candidates.get(0), item.getReleaseYear(),
                        type == MediaType.SHOW ? 1 : null,
                        type == MediaType.SHOW ? 1 : null);
                MetadataService.MatchResult match = metadata.match(parsed, candidates);
                if (match.candidate() != null && match.status() != MatchStatus.UNMATCHED) {
                    return applyMetadata(item, match);
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("rematch failed for [{}]: {}", item.getTitle(), e.getMessage());
            return false;
        }
    }

    /**
     * 把"标题和某条已匹配条目相同"的未匹配条目并进去。
     *
     * <p>典型场景：同一部剧存在两个目录，一个识别成功、一个失败，
     * 失败的那条没有 tmdbId，永远合并不了，于是墙上出现两张同名片。
     */
    public int mergeDuplicates() {
        List<MediaItem> all = items.findAll();
        java.util.Map<String, MediaItem> matched = new java.util.HashMap<>();
        for (MediaItem item : all) {
            if (item.getStatus() == MatchStatus.MATCHED && item.getTitle() != null) {
                matched.putIfAbsent(item.getTitle().trim().toLowerCase(), item);
            }
        }
        int merged = 0;
        for (MediaItem item : all) {
            if (item.getStatus() == MatchStatus.MATCHED || item.getTitle() == null) {
                continue;
            }
            MediaItem target = matched.get(item.getTitle().trim().toLowerCase());
            if (target == null || target.getId().equals(item.getId())) {
                continue;
            }
            for (MediaFile file : files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId())) {
                file.setMediaItemId(target.getId());
                files.save(file);
            }
            items.delete(item);
            merged++;
            log.info("合并重复条目：[{}] → [{}]", item.getTitle(), target.getTitle());
        }
        return merged;
    }

    /**
     * 扫描前先跑一遍配置的命令（典型用途：重启 OpenList 清掉目录缓存）。
     * 失败只记日志，不阻断扫描。
     */
    private void runRefreshCommand() {
        String command = props.scan() == null ? null : props.scan().refreshCommand();
        if (command == null || command.isBlank()) {
            return;
        }
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        try {
            ProcessBuilder builder = windows
                    ? new ProcessBuilder("cmd", "/c", command)
                    : new ProcessBuilder("sh", "-c", command);
            builder.redirectErrorStream(true);
            builder.directory(new java.io.File(System.getProperty("user.dir")));
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8).trim();
            if (!process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
                log.warn("扫描前刷新命令超时：{}", command);
                return;
            }
            log.info("扫描前刷新完成（exit={}）：{}", process.exitValue(), output);
        } catch (Exception e) {
            log.warn("扫描前刷新命令失败：{}（{}）", command, e.getMessage());
        }
    }

    /** 待落库的一个文件：先把"怎么搜"算好，再并行去 TMDB 匹配，最后串行写数据库 */
    private static final class Pending {
        final RemoteFile video;
        final ParsedName parsed;
        final ParsedName effective;
        final List<String> candidates;
        final String folderKey;
        final boolean weakTitle;
        MetadataService.MatchResult match;

        Pending(RemoteFile video, ParsedName parsed, ParsedName effective,
                List<String> candidates, String folderKey, boolean weakTitle) {
            this.video = video;
            this.parsed = parsed;
            this.effective = effective;
            this.candidates = candidates;
            this.folderKey = folderKey;
            this.weakTitle = weakTitle;
        }

        /**
         * 只有"文件名本身没给出片名"（S01E01.mp4 这种）才按目录合并匹配。
         * 文件名里有片名的，各自匹配，避免用错别人的结果。
         */
        String key() {
            return parsed.isEpisode() && folderKey != null && weakTitle
                    ? "E:" + folderKey
                    : "F:" + video.path();
        }
    }

    private Pending prepare(RemoteFile video) {
        ParsedName parsed = FileNameParser.parse(video.name());
        // 季号可能只写在目录名里（国土安全/S01/01.mkv），文件名没有的时候补上
        if (parsed.season() == null) {
            Integer season = FolderHints.seasonFromPath(video.path());
            if (season != null) {
                parsed = new ParsedName(parsed.title(), parsed.year(), season, parsed.episode());
            }
        }
        String folderKey = parentOf(video.path());

        List<String> candidates = new ArrayList<>();
        if (!FolderHints.isWeakTitle(parsed.title())) {
            candidates.add(parsed.title());
        }
        for (String hint : FolderHints.candidates(video.path())) {
            if (!candidates.contains(hint)) {
                candidates.add(hint);
            }
        }
        String mountName = storage.mountName();
        if (mountName != null && !mountName.isBlank() && !candidates.contains(mountName)) {
            candidates.add(mountName);
        }
        if (candidates.isEmpty()) {
            candidates.add(parsed.title());
        }
        ParsedName effective = new ParsedName(candidates.get(0), parsed.year(),
                parsed.season(), parsed.episode());
        log.debug("prepare {} -> candidates={} episode={}-{}", video.name(), candidates,
                parsed.season(), parsed.episode());
        return new Pending(video, parsed, effective, candidates, folderKey,
                FolderHints.isWeakTitle(parsed.title()));
    }

    /** TMDB 匹配是纯网络等待，8 路并发能把这一段从分钟级压到十几秒 */
    private void matchInParallel(List<Pending> pending) {
        if (pending.isEmpty()) {
            return;
        }
        java.util.Map<String, MetadataService.MatchResult> cache = new java.util.concurrent.ConcurrentHashMap<>();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for (Pending p : pending) {
                futures.add(pool.submit(() -> {
                    try {
                        cache.computeIfAbsent(p.key(),
                                k -> metadata.match(p.effective, p.candidates));
                    } catch (Exception e) {
                        log.debug("match failed: {} ({})", p.video.path(), e.getMessage());
                    }
                }));
            }
            for (var future : futures) {
                try {
                    future.get();
                } catch (Exception ignored) {
                    // 单个文件失败不影响整体
                }
            }
        }
        MetadataService.MatchResult fallback = new MetadataService.MatchResult(
                null, MatchStatus.UNMATCHED, 0);
        for (Pending p : pending) {
            p.match = cache.getOrDefault(p.key(), fallback);
        }
    }

    /** 重新下载所有海报/背景图（改了图片规格后用它升级，不用整库重扫） */
    public int refetchImages() {
        List<MediaItem> all = items.findAll();
        for (MediaItem item : all) {
            item.setPosterFile(null);
            item.setBackdropFile(null);
            items.save(item);
        }
        fillPostersAsync();
        return all.size();
    }

    /** 给历史数据补季号：只处理"有集号但没季号"的文件 */
    private int backfillSeasons() {
        int filled = 0;
        for (MediaFile file : files.findAll()) {
            if (file.getSeason() != null || file.getEpisode() == null || file.getPath() == null) {
                continue;
            }
            Integer season = FolderHints.seasonFromPath(file.getPath());
            if (season != null) {
                file.setSeason(season);
                files.save(file);
                filled++;
            }
        }
        if (filled > 0) {
            log.info("回填季号：{} 个文件", filled);
        }
        return filled;
    }

    /** 把一个文件挂到已有条目上 */
    private void attachFile(MediaItem item, ParsedName parsed, String path,
                            String fileName, long size, long mtime) {
        MediaFile file = files.findByPath(path).orElseGet(MediaFile::new);
        file.setMediaItemId(item.getId());
        file.setPath(path);
        file.setFileName(fileName);
        file.setSize(size);
        file.setModifiedAt(mtime);
        file.setSeason(parsed.season());
        file.setEpisode(parsed.episode());
        files.save(file);
        // 海报不在这里下载：扫描结束后统一并行下载，避免一张张串行等网络
    }

    /** 扫描结束后并行补海报（串行下载是扫描慢的主要原因） */
    private void fillPostersAsync() {
        List<MediaItem> need = items.findAll().stream()
                .filter(i -> i.getPosterFile() == null || i.getBackdropFile() == null)
                .toList();
        if (need.isEmpty()) {
            return;
        }
        long started = System.currentTimeMillis();
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            for (MediaItem item : need) {
                pool.submit(() -> {
                    try {
                        if (item.getPosterFile() == null) {
                            item.setPosterFile(posters.ensure(item));
                        }
                        if (item.getBackdropFile() == null) {
                            item.setBackdropFile(posters.ensureBackdrop(item));
                        }
                        items.save(item);
                    } catch (Exception e) {
                        log.debug("海报下载失败 [{}]: {}", item.getTitle(), e.getMessage());
                    }
                });
            }
        }
        log.info("海报补全：{} 部，用时 {} 秒", need.size(),
                (System.currentTimeMillis() - started) / 1000);
    }

    private MediaItem resolveItem(ParsedName parsed, MetadataService.MatchResult match, String folderKey) {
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
        // 没匹配到元数据时，同一目录下的文件天然是同一部剧——不依赖 TMDB 也能正确分组
        if (item == null && folderKey != null) {
            item = items.findFirstByFolderKeyAndType(folderKey, type).orElse(null);
        }
        if (item == null && title != null) {
            // 同一部剧的多集要聚到同一个条目上，所以这里必须按（标题 + 年份 + 类型）回查
            item = year != null
                    ? items.findFirstByTitleAndReleaseYearAndType(title, year, type).orElse(null)
                    : items.findFirstByTitleAndType(title, type).orElse(null);
        }
        if (item == null) {
            item = new MediaItem(type, title);
            item.setFolderKey(folderKey);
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
            item.setGenreIds(joinGenres(candidate.genreIds()));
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

    /**
     * 只重新识别"未匹配"的条目，不动已经识别好的。
     *
     * <p>用在两个场景：刚配置好 AI、或者改了规则之后，不想全量重扫。
     */
    public RematchResult rematch() {
        metadata.clearCaches();
        int processed = 0;
        int matched = 0;

        List<MediaItem> targets = items.findAll().stream()
                .filter(i -> i.getStatus() != MatchStatus.MATCHED)
                .toList();
        progress.startRematch(targets.size());

        for (MediaItem item : targets) {
            processed++;
            progress.tick();
            if (rematchOne(item)) {
                matched++;
            }
        }
        int merged = mergeDuplicates();
        log.info("rematch done: processed={} matched={} merged={}", processed, matched, merged);
        progress.done("AI 识别完成：处理 " + processed + " 部，新识别 " + matched + " 部"
                + (merged > 0 ? "，合并重复 " + merged + " 条" : ""));
        return new RematchResult(processed, matched);
    }

    private boolean applyMetadata(MediaItem item, MetadataService.MatchResult match) {
        MetadataCandidate candidate = match.candidate();

        // 兜底保护：这个条目已经有 S01E01 这类集号了，绝不接受一个电影类型的候选
        if (candidate.type() == MediaType.MOVIE
                && files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId())
                        .stream().anyMatch(f -> f.getEpisode() != null || f.getSeason() != null)) {
            log.warn("拒绝把剧集条目匹配成电影：[{}] × [{}]", item.getTitle(), candidate.title());
            return false;
        }

        // 同一个 TMDB 条目已经被别的 MediaItem 占了（同一部剧的两个目录）→ 合并而不是覆盖
        Optional<MediaItem> claimed = items.findByTmdbId(candidate.externalId());
        if (claimed.isPresent() && !claimed.get().getId().equals(item.getId())) {
            for (MediaFile file : files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId())) {
                file.setMediaItemId(claimed.get().getId());
                files.save(file);
            }
            items.delete(item);
            log.info("合并重复条目：[{}] → [{}]", item.getTitle(), claimed.get().getTitle());
            return true;
        }

        item.setTmdbId(candidate.externalId());
        item.setTitle(candidate.title() != null ? candidate.title() : item.getTitle());
        item.setOriginalTitle(candidate.originalTitle());
        item.setReleaseYear(candidate.year());
        item.setOverview(candidate.overview());
        item.setRating(candidate.rating());
        item.setTmdbPosterPath(candidate.posterPath());
        item.setTmdbBackdropPath(candidate.backdropPath());
        item.setGenreIds(joinGenres(candidate.genreIds()));
        item.setType(candidate.type());
        item.setStatus(match.status());
        item.setConfidence(match.score());
        // 清掉旧的占位图，强制重新下载真实海报
        item.setPosterFile(null);
        item.setBackdropFile(null);
        item.touch();
        items.save(item);

        item.setPosterFile(posters.ensure(item));
        item.setBackdropFile(posters.ensureBackdrop(item));
        items.save(item);
        return true;
    }

    public MediaDetail detail(Long id) {
        MediaItem item = items.findById(id)
                .orElseThrow(() -> new NoSuchElementException("媒体不存在：" + id));
        List<MediaFileDto> fileDtos = files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(id).stream()
                .map(f -> new MediaFileDto(f.getId(), f.getFileName(), f.getSeason(), f.getEpisode(),
                        f.getSize(), "/api/stream/" + f.getId(), storage.openUrl(f.getPath()), f.getPath()))
                .toList();
        return new MediaDetail(toCard(item, fileDtos.size()), item.getOriginalTitle(),
                item.getOverview(), fileDtos);
    }

    private static String parentOf(String path) {
        if (path == null) {
            return null;
        }
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : null;
    }

    private static String joinGenres(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        return String.join(",", ids.stream().map(String::valueOf).toList());
    }

    private static List<Integer> parseGenres(String csv) {
        if (csv == null || csv.isBlank()) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            try {
                out.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException ignored) {
                // 忽略
            }
        }
        return out;
    }

    private MediaCard toCard(MediaItem item, long fileCount) {
        String subtitle = item.getType() == MediaType.SHOW
                ? "共 " + fileCount + " 集"
                : (item.getReleaseYear() == null ? "" : item.getReleaseYear() + " 年");
        // 带上 updatedAt 做版本号：重新刮削后海报文件名不变（tmdb-{id}.jpg），
// 不加版本号浏览器会一直显示缓存里的旧图
        String version = "?v=" + item.getUpdatedAt().toEpochMilli();
        String posterUrl = item.getPosterFile() == null ? null : "/posters/" + item.getPosterFile() + version;
        String backdropUrl = item.getBackdropFile() == null ? null : "/posters/" + item.getBackdropFile() + version;
        return new MediaCard(item.getId(), item.getTitle(), item.getReleaseYear(),
                item.getType().name(), posterUrl, backdropUrl, item.getRating(), fileCount,
                item.getStatus().name(), subtitle, parseGenres(item.getGenreIds()),
                // 本地生成的占位图（local-xxx.svg）不算真海报
                item.getPosterFile() != null && item.getPosterFile().startsWith("tmdb-"));
    }
}
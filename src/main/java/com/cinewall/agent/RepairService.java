package com.cinewall.agent;

import com.cinewall.library.LibraryService;
import com.cinewall.library.MatchStatus;
import com.cinewall.library.MediaFile;
import com.cinewall.library.MediaFileRepository;
import com.cinewall.library.MediaItem;
import com.cinewall.library.MediaItemRepository;
import com.cinewall.library.MediaType;
import com.cinewall.metadata.MetadataCandidate;
import com.cinewall.metadata.MetadataProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 片库管家：列出认不出来的条目 → 让 agent 提议 → 用户确认后写入 → 校验结果。
 *
 * <p>写操作永远是"用户点了确认才执行"，因为模型会猜错，而片库是用户的东西。
 */
@Service
public class RepairService {

    private static final Logger log = LoggerFactory.getLogger(RepairService.class);

    private final MediaItemRepository items;
    private final MediaFileRepository files;
    private final MetadataProvider metadata;
    private final LibraryService library;
    private final RepairAgent agent;
    private final AgentActionRepository actions;

    public RepairService(MediaItemRepository items, MediaFileRepository files,
                         MetadataProvider metadata, LibraryService library,
                         RepairAgent agent, AgentActionRepository actions) {
        this.items = items;
        this.files = files;
        this.metadata = metadata;
        this.library = library;
        this.agent = agent;
        this.actions = actions;
    }

    /** 待处理的条目：没匹配上，或者置信度很低 */
    public record PendingItem(Long id, String title, String fileName, String path,
                              Integer season, Integer episode, long size, int fileCount,
                              String type, String status) {
    }

    public record PlanView(Long itemId, String currentTitle, Long tmdbId, String title,
                           Integer year, Double confidence, String reason, boolean usable) {
    }

    public record ApplyResult(boolean ok, String message, String title, Integer year,
                              String posterUrl, String tmdbId) {
    }

    public List<PendingItem> pending(int limit) {
        List<PendingItem> out = new ArrayList<>();
        List<MediaItem> all = items.findAll();
        all.sort(Comparator.comparing(MediaItem::getUpdatedAt,
                Comparator.nullsLast(Comparator.naturalOrder())).reversed());
        for (MediaItem item : all) {
            boolean unresolved = item.getTmdbId() == null
                    || item.getStatus() == MatchStatus.UNMATCHED
                    || item.getStatus() == MatchStatus.GUESSED;
            if (!unresolved) {
                continue;
            }
            List<MediaFile> itemFiles = files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(item.getId());
            MediaFile first = itemFiles.isEmpty() ? null : itemFiles.get(0);
            out.add(new PendingItem(
                    item.getId(),
                    item.getTitle(),
                    first == null ? "" : first.getFileName(),
                    first == null ? "" : first.getPath(),
                    first == null ? null : first.getSeason(),
                    first == null ? null : first.getEpisode(),
                    first == null ? 0 : first.getSize(),
                    itemFiles.size(),
                    item.getType() == null ? "SHOW" : item.getType().name(),
                    item.getStatus() == null ? "UNMATCHED" : item.getStatus().name()));
            if (out.size() >= limit) {
                break;
            }
        }
        return out;
    }

    public PlanView plan(Long itemId) {
        MediaItem item = items.findById(itemId).orElse(null);
        if (item == null) {
            return new PlanView(itemId, "", null, null, null, 0.0, "条目不存在", false);
        }
        if (!agent.enabled()) {
            return new PlanView(itemId, item.getTitle(), null, null, null, 0.0,
                    "未启用 AI：请先在「AI 识别」里填写 API Key", false);
        }
        List<MediaFile> itemFiles = files.findByMediaItemIdOrderBySeasonAscEpisodeAsc(itemId);
        RepairAgent.Decision decision = agent.plan(item, itemFiles);
        actions.save(AgentAction.of(itemId, decision.tmdbId(), item.getTitle(),
                decision.title(), decision.confidence(), decision.reason(), "PROPOSE"));
        boolean usable = decision.usable() && decision.confidence() != null && decision.confidence() >= 0.4;
        return new PlanView(itemId, item.getTitle(), decision.tmdbId(), decision.title(),
                decision.year(), decision.confidence(), decision.reason(), usable);
    }

    /** 用户确认后写入，然后回读校验 */
    public ApplyResult apply(Long itemId, Long tmdbId, String title, Integer year, String type, Double confidence) {
        MediaItem item = items.findById(itemId).orElse(null);
        if (item == null) {
            return new ApplyResult(false, "条目不存在", null, null, null, null);
        }
        String fromTitle = item.getTitle();
        MetadataCandidate candidate = resolveCandidate(tmdbId, title, year, type);
        if (candidate == null) {
            actions.save(AgentAction.of(itemId, tmdbId, fromTitle, title, confidence,
                    "TMDB 上找不到该条目", "APPLY_FAILED"));
            return new ApplyResult(false, "TMDB 上找不到该条目（可能网络不通）", null, null, null, null);
        }
        boolean applied;
        try {
            applied = library.applyCandidate(itemId, candidate);
        } catch (Exception e) {
            log.warn("agent 写入失败：{}", e.getMessage());
            actions.save(AgentAction.of(itemId, tmdbId, fromTitle, title, confidence,
                    e.getMessage(), "APPLY_FAILED"));
            return new ApplyResult(false, "写入失败：" + e.getMessage(), null, null, null, null);
        }
        if (!applied) {
            actions.save(AgentAction.of(itemId, tmdbId, fromTitle, title, confidence,
                    "写入被拒绝（可能是电影/剧集类型冲突）", "APPLY_FAILED"));
            return new ApplyResult(false, "写入被拒绝：类型冲突（是剧集却选了电影）", null, null, null, null);
        }

        // 校验：条目可能被合并进另一条（同一 TMDB id 已存在），所以找不到也算成功
        MediaItem after = items.findById(itemId).orElse(null);
        if (after == null) {
            actions.save(AgentAction.of(itemId, tmdbId, fromTitle, title, confidence,
                    "已合并到同名条目", "APPLY"));
            return new ApplyResult(true, "已合并到已有条目", title, year, null, String.valueOf(tmdbId));
        }
        boolean ok = tmdbId.equals(after.getTmdbId());
        String posterUrl = after.getPosterFile() == null ? null : "/posters/" + after.getPosterFile();
        actions.save(AgentAction.of(itemId, tmdbId, fromTitle, after.getTitle(), confidence,
                ok ? "已写入并通过校验" : "写入后 tmdbId 不一致", ok ? "APPLY" : "APPLY_FAILED"));
        if (!ok) {
            return new ApplyResult(false, "写入后校验失败", after.getTitle(), after.getReleaseYear(), posterUrl,
                    String.valueOf(after.getTmdbId()));
        }
        return new ApplyResult(true, "修复完成", after.getTitle(), after.getReleaseYear(), posterUrl,
                String.valueOf(after.getTmdbId()));
    }

    /**
     * 从 TMDB 重新取一份该条目的完整信息。
     *
     * <p>agent 只给了 id 和名字，而写入需要海报路径、简介等字段，所以按名字再搜一次、
     * 挑 id 相同的那个候选。搜不到就直接失败，不拿残缺数据写库。
     */
    private MetadataCandidate resolveCandidate(Long tmdbId, String title, Integer year, String type) {
        if (tmdbId == null || title == null || title.isBlank()) {
            return null;
        }
        MediaType mediaType = "movie".equalsIgnoreCase(type) ? MediaType.MOVIE : MediaType.SHOW;
        List<MetadataCandidate> found = metadata.search(title, year, mediaType);
        MetadataCandidate exact = pick(found, tmdbId);
        if (exact != null) {
            return exact;
        }
        List<MetadataCandidate> other = metadata.search(title, null,
                mediaType == MediaType.SHOW ? MediaType.MOVIE : MediaType.SHOW);
        exact = pick(other, tmdbId);
        if (exact != null) {
            return exact;
        }
        List<MetadataCandidate> loose = metadata.search(title, null, mediaType);
        return pick(loose, tmdbId);
    }

    private static MetadataCandidate pick(List<MetadataCandidate> list, Long tmdbId) {
        if (list == null) {
            return null;
        }
        for (MetadataCandidate candidate : list) {
            if (tmdbId.equals(candidate.externalId())) {
                return candidate;
            }
        }
        return null;
    }

    public List<AgentAction> recentActions() {
        return actions.findTop50ByOrderByCreatedAtDesc();
    }
}
package com.cinewall.agent;

import com.cinewall.library.MediaType;
import com.cinewall.metadata.MetadataCandidate;
import com.cinewall.metadata.MetadataProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 给 AI 用的工具集：模型只能通过这里查 TMDB，不允许凭记忆编片子。
 *
 * <p>工具返回值刻意做得很小（只给 id / 片名 / 年份 / 类型 / 评分 / 简介前 120 字），
 * 因为每次工具调用都要塞回上下文，字段越少 token 越省、判断也越不容易被干扰。
 */
@Component
public class RepairTools {

    private static final int OVERVIEW_LIMIT = 120;

    private final MetadataProvider provider;

    public RepairTools(MetadataProvider provider) {
        this.provider = provider;
    }

    public record ToolCandidate(
            long id,
            String title,
            String originalTitle,
            Integer year,
            String type,
            Double rating,
            String overview) {
    }

    @Tool(description = """
            在 TMDB 上搜索影视作品，返回候选列表。
            返回字段：id（TMDB 编号）、title（中文名）、originalTitle（原名）、year（年份）、
            type（movie/tv）、rating（评分）、overview（简介片段）。
            可以多次调用，用不同的关键词或去掉/加上年份来扩大或收窄结果。
            """)
    public List<ToolCandidate> searchTmdb(
            @ToolParam(description = "片名关键词，用中文正式名；不要带分辨率、字幕组、集号") String query,
            @ToolParam(description = "上映年份，不确定就传 0") int year,
            @ToolParam(description = "类型：movie 或 tv，不确定就传 tv") String type) {

        if (query == null || query.isBlank()) {
            return List.of();
        }
        MediaType mediaType = "movie".equalsIgnoreCase(type) ? MediaType.MOVIE : MediaType.SHOW;
        List<MetadataCandidate> found = provider.search(query.trim(), year > 0 ? year : null, mediaType);
        if (found == null || found.isEmpty()) {
            // 类型猜错时换个类型再试一次，省得模型自己再调一轮
            found = provider.search(query.trim(), year > 0 ? year : null,
                    mediaType == MediaType.SHOW ? MediaType.MOVIE : MediaType.SHOW);
        }
        if (found == null) {
            return List.of();
        }
        return found.stream()
                .filter(c -> c.externalId() != null)
                .limit(8)
                .map(c -> new ToolCandidate(
                        c.externalId(),
                        c.title(),
                        c.originalTitle(),
                        c.year(),
                        c.type() == MediaType.MOVIE ? "movie" : "tv",
                        c.rating(),
                        shorten(c.overview())))
                .toList();
    }

    private static String shorten(String text) {
        if (text == null) {
            return "";
        }
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= OVERVIEW_LIMIT ? clean : clean.substring(0, OVERVIEW_LIMIT) + "…";
    }
}
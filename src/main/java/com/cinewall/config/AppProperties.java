package com.cinewall.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "cinewall")
public record AppProperties(
        String libraryRoot,
        String dataDir,
        long minFileSizeMb,
        List<String> videoExtensions,
        Tmdb tmdb,
        Storage storage,
        Webdav webdav,
        Filter filter,
        Scan scan,
        Player player,
        Ai ai) {

    /**
     * 本地播放器（方案一）：点「用 mpv 打开」时由后端启动播放器。
     *
     * <p>播放器必须和本应用在同一台机器上，因为链接是 {@code 127.0.0.1}。
     */
    public record Player(boolean enabled, String command, String args) {
    }

    /**
     * 扫描前的准备动作。
     *
     * <p>网盘（OpenList）会缓存目录列表，刚上传的文件在缓存过期前看不到；
     * refreshCommand 配成重启 OpenList 的脚本，就能做到"点扫描 = 保证看到最新文件"。
     */
    public record Scan(String refreshCommand) {
    }

    /**
     * LLM 兜底：只在规则识别失败时调用。
     * mode 为 api 时走云端（DeepSeek/智谱/OpenAI 都兼容），ollama 时走本地。
     */
    public record Ai(boolean enabled, String mode, String baseUrl, String apiKey, String model,
                     int maxCallsPerScan) {

        public boolean usable() {
            return enabled && apiKey != null && !apiKey.isBlank() && !"unset".equals(apiKey);
        }
    }

    /** 影视内容过滤：分数低于 minScore 的文件不当作影视作品 */
    public record Filter(boolean enabled, int minScore, List<String> excludeDirs, List<String> excludeKeywords) {

        /**
         * 内置黑名单：这些目录无论如何都不扫。
         * 不依赖用户配置——开源给别人的时候，谁的网盘里都有备份、回收站、聊天记录。
         */
        private static final List<String> BUILTIN_SKIP = List.of(
                "我的备份", "备份", "备份文件", "文件还原", "回收站", "手机备份", "相册备份",
                "backup", "backups", "$recycle.bin", "system volume information",
                "xwechat_files", "wechat files", "wechatfiles", "qq file", "qqfile",
                "node_modules", ".git", "__pycache__");

        /** 这个目录名是否应该整棵跳过（遍历阶段就要判断，否则会爬进微信备份这种深不见底的目录） */
        public boolean skips(String name) {
            if (name == null || name.isBlank()) {
                return false;
            }
            String lower = name.toLowerCase(java.util.Locale.ROOT);
            for (String builtin : BUILTIN_SKIP) {
                if (lower.contains(builtin)) {
                    return true;
                }
            }
            if (excludeDirs == null) {
                return false;
            }
            for (String dir : excludeDirs) {
                if (dir != null && !dir.isBlank() && lower.contains(dir.toLowerCase(java.util.Locale.ROOT))) {
                    return true;
                }
            }
            return false;
        }

        /** 路径里任意一段命中排除目录就跳过（本地目录用） */
        public boolean skipsAnySegment(String path) {
            if (path == null) {
                return false;
            }
            for (String segment : path.replace('\\', '/').split("/")) {
                if (skips(segment)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** local | webdav */
    public record Storage(String type) {
    }

    /** OpenList 的 WebDAV 入口，比如 http://127.0.0.1:5244/dav */
    public record Webdav(String url, String username, String password) {
    }

    public record Tmdb(String apiKey, String baseUrl, String imageBaseUrl, String backdropBaseUrl,
                       String language, String proxyHost, Integer proxyPort) {

        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }

        public boolean proxyEnabled() {
            return proxyHost != null && !proxyHost.isBlank() && proxyPort != null && proxyPort > 0;
        }
    }
}
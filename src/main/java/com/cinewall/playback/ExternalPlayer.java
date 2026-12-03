package com.cinewall.playback;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 用本机的视频播放器（默认 mpv）播放影片。
 *
 * <p>为什么需要它：浏览器只能解 mp4/H.264，网盘里的 mkv + H.265 放不了。
 * 交给 mpv 这类原生播放器，4K/HDR/内封字幕都能正常播。
 *
 * <p>代价是播放器必须和本应用在同一台机器（链接指向 127.0.0.1）。
 */
@Service
public class ExternalPlayer {

    private static final Logger log = LoggerFactory.getLogger(ExternalPlayer.class);

    private final AppProperties props;

    public ExternalPlayer(AppProperties props) {
        this.props = props;
    }

    public boolean enabled() {
        return props.player() != null && props.player().enabled();
    }

    /**
     * 播放器是否真的能用：路径存在，或者在 PATH 里能找到。
     * 打包给普通用户后，最常见的错误就是"没装 mpv"，所以要能检测出来。
     */
    public boolean available() {
        if (!enabled()) {
            return false;
        }
        String command = props.player().command();
        if (command == null || command.isBlank()) {
            return false;
        }
        try {
            Path path = Path.of(command);
            if (path.isAbsolute() || command.contains("/") || command.contains("\\")) {
                return Files.isRegularFile(path);
            }
        } catch (Exception e) {
            return false;
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return false;
        }
        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            try {
                Path candidate = Path.of(dir, command);
                if (Files.isRegularFile(candidate)) {
                    return true;
                }
                Path exe = Path.of(dir, command + ".exe");
                if (Files.isRegularFile(exe)) {
                    return true;
                }
            } catch (Exception ignored) {
                // 路径里有非法字符就跳过
            }
        }
        return false;
    }

    public String commandLabel() {
        if (props.player() == null || props.player().command() == null) {
            return "mpv";
        }
        String command = props.player().command().trim();
        // 只取文件名给前端展示：C:\tools\mpv\mpv.exe → mpv
        int slash = Math.max(command.lastIndexOf('/'), command.lastIndexOf('\\'));
        String name = slash >= 0 ? command.substring(slash + 1) : command;
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /**
     * 启动播放器。方法在播放器成功拉起后立即返回（不等它播完）。
     *
     * @throws IllegalStateException 播放器没启用或启动失败
     */
    public void open(String url, String title) {
        open(url, title, null);
    }

    /**
     * @param startSeconds 从这个秒数开始播（续播），null 表示从头
     */
    public void open(String url, String title, Integer startSeconds) {
        if (!enabled()) {
            throw new IllegalStateException("本地播放器未启用");
        }
        List<String> command = new ArrayList<>();
        command.add(props.player().command());
        String args = props.player().args();
        if (args != null && !args.isBlank()) {
            for (String arg : args.trim().split("\\s+")) {
                if (!arg.isBlank()) {
                    command.add(arg);
                }
            }
        }
        if (startSeconds != null && startSeconds > 0) {
            command.add("--start=" + startSeconds);
        }
        if (title != null && !title.isBlank()) {
            command.add("--title=" + title);
        }
        command.add(url);

        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process process = builder.start();

            // 命令不存在时 start() 会抛异常；但"启动了立刻退出"（比如路径写错）只能这样判断
            if (!process.waitFor(800, TimeUnit.MILLISECONDS)) {
                bringToFront(process.pid());
                log.info("已启动播放器：{}", String.join(" ", command));
                return;
            }
            int code = process.exitValue();
            if (code != 0) {
                throw new IllegalStateException("播放器启动后立即退出（退出码 " + code + "），请检查路径：" + props.player().command());
            }
            log.info("已启动播放器：{}", String.join(" ", command));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("启动播放器失败：" + e.getMessage()
                    + "（命令：" + props.player().command() + "）");
        }
    }

    /**
     * 把播放器窗口拉到前台一次。
     *
     * <p>不用 mpv 的 {@code --ontop}：那是"永远置顶"，切回浏览器时会被挡。
     * 这里用一个小 PowerShell 脚本激活窗口，之后再切窗口就正常了。
     */
    private void bringToFront(long pid) {
        try {
            Path script = Path.of(System.getProperty("user.dir"), "scripts", "focus-window.ps1");
            if (!Files.isRegularFile(script)) {
                log.debug("找不到 focus-window.ps1，跳过前台激活");
                return;
            }
            new ProcessBuilder("powershell", "-NoProfile", "-ExecutionPolicy", "Bypass",
                    "-WindowStyle", "Hidden", "-File", script.toString(),
                    "-ProcessId", String.valueOf(pid))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (Exception e) {
            log.debug("前台激活失败：{}", e.getMessage());
        }
    }

    /** 给前端展示用：是否启用、是否可用、叫什么名字 */
    public record Info(boolean enabled, boolean available, String command) {
    }

    public Info info() {
        return new Info(enabled(), available(), commandLabel());
    }

    /** 只是为了不让 IDE 报 unused 的常量，保留给后续超时配置用 */
    @SuppressWarnings("unused")
    private static final Duration START_TIMEOUT = Duration.ofMillis(800);
}
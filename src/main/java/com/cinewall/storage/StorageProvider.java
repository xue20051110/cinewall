package com.cinewall.storage;

import java.util.List;
import java.util.Optional;

/**
 * 存储抽象：M0 只有本地目录，M1 会加 OpenList(WebDAV)，将来还能加夸克/阿里云盘。
 *
 * <p>这个接口存在的唯一目的：让 {@code LibraryService} 和 {@code StreamController}
 * 不知道"文件到底在哪"，只跟它打交道。
 */
public interface StorageProvider {

    /** 稳定的标识，会写进 MediaFile.source，用来区分不同来源 */
    String id();

    /** 给人看的名字，比如"本地目录"、"我的网盘" */
    String label();

    /** 存储当前是否可用（目录存在 / 网盘已授权）。不可用时扫描直接给出提示，而不是抛异常。 */
    default boolean available() {
        return true;
    }

    /** 递归列出所有视频文件。M1 先简单粗暴全量列，M2 再加增量。 */
    List<RemoteFile> listVideos();

    /** 单个文件信息，拿不到就返回 empty */
    Optional<RemoteFile> stat(String path);

    /** 换一个可播放地址（本地是 file://，网盘是带时效的直链） */
    PlayTarget resolve(String path);

    /**
     * 这个文件在存储的 Web 界面里的位置（用于"打开所在目录"）。
     * 本地文件没有可打开的网页，返回 null。
     */
    default String openUrl(String path) {
        return null;
    }

    /**
     * 挂载点自己的名字。
     * 用户直接挂某一部剧的目录时（/夸克/大染坊.4K），相对路径里没有剧名，
     * 只能靠这个名字兜底。
     */
    default String mountName() {
        return null;
    }
}
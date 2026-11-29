package com.cinewall.storage;

/**
 * 存储层看到的一个文件。
 *
 * <p>{@code path} 是该存储内部的唯一路径：本地是绝对路径，WebDAV 是 /电影/xxx.mkv。
 */
public record RemoteFile(String path, String name, long size, long modifiedAt) {
}
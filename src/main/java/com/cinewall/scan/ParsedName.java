package com.cinewall.scan;

/**
 * 从文件名里解析出来的信息。AI 识别（M2）会在这个基础上做兜底和纠错。
 */
public record ParsedName(String title, Integer year, Integer season, Integer episode) {

    public boolean isEpisode() {
        return season != null || episode != null;
    }
}
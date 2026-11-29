package com.cinewall.storage;

import java.time.Instant;
import java.util.Map;

/**
 * 播放目标。
 *
 * <p>{@code headers} 很关键：网盘直链常校验 UA/Referer，浏览器 <video> 又设不了请求头，
 * 所以"能不能直连"必须变成数据，让播放层决定走 302 还是自己代理。
 *
 * @param url        播放地址
 * @param headers    必须附带的请求头（可为空）
 * @param directPlay 浏览器能否直接播（本地文件、或允许跨域直链）
 * @param expiresAt  直链过期时间，本地为 null
 */
public record PlayTarget(String url, Map<String, String> headers, boolean directPlay, Instant expiresAt) {
}
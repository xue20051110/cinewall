package com.cinewall.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 给 LLM 调用套一层硬超时。
 *
 * <p>Spring AI 底层会重试，网络不通时可能挂很久。扫描是同步流程，
 * 一次调用卡住就会让整个「扫描」看起来死掉，所以必须兜住。
 */
final class AiCalls {

    private static final Logger log = LoggerFactory.getLogger(AiCalls.class);

    private AiCalls() {
    }

    static <T> T withTimeout(Duration timeout, Callable<T> action, T fallback) {
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        Future<T> future = pool.submit(action);
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("AI 调用超时（{} 秒）", timeout.toSeconds());
            return fallback;
        } catch (Exception e) {
            log.warn("AI 调用失败：{}", e.getMessage());
            return fallback;
        } finally {
            pool.shutdownNow();
        }
    }
}
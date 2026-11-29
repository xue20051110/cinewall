package com.cinewall.metadata;

import com.cinewall.config.AppProperties;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.net.InetSocketAddress;
import java.net.Proxy;

/**
 * 统一的 HTTP 工厂。
 *
 * <p>存在的理由：Java 默认**不读** Windows 的「系统代理」，
 * 而 curl / 浏览器会读。所以很多人遇到「浏览器能打开 TMDB，Java 却 connect timed out」。
 * 这里按配置显式挂上代理，比要求用户加一堆 JVM 参数友好得多。
 */
final class HttpClients {

    private HttpClients() {
    }

    static SimpleClientHttpRequestFactory requestFactory(AppProperties.Tmdb cfg,
                                                         int connectTimeoutMillis,
                                                         int readTimeoutMillis) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMillis);
        factory.setReadTimeout(readTimeoutMillis);
        if (cfg.proxyEnabled()) {
            factory.setProxy(new Proxy(Proxy.Type.HTTP,
                    new InetSocketAddress(cfg.proxyHost(), cfg.proxyPort())));
        }
        return factory;
    }
}
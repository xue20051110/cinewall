package com.cinewall.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;

/**
 * 把 ./data/posters 目录暴露成 /posters/**，前端直接 <img src="/posters/xxx.jpg">。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties props;

    public WebConfig(AppProperties props) {
        this.props = props;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path posters = Path.of(props.dataDir(), "posters").toAbsolutePath().normalize();
        String location = "file:" + posters.toString().replace('\\', '/') + "/";
        registry.addResourceHandler("/posters/**")
                .addResourceLocations(location)
                .setCachePeriod(3600);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // Vite 开发服务器默认 5173；生产同源部署时不会触发 CORS
        registry.addMapping("/api/**")
                .allowedOrigins("http://localhost:5173", "http://127.0.0.1:5173")
                .allowedMethods("GET", "POST", "DELETE", "PUT");
        registry.addMapping("/posters/**")
                .allowedOrigins("http://localhost:5173", "http://127.0.0.1:5173");
    }
}
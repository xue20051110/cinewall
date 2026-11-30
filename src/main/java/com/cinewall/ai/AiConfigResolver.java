package com.cinewall.ai;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 解析"当前该用哪套 AI 配置"。
 *
 * <p>优先级（用户拍板的 C+A 方案）：
 * <ol>
 *   <li>环境变量 {@code AI_API_KEY}（Docker / 高级用户）</li>
 *   <li>数据库里的加密配置（网页上点按钮填的）</li>
 *   <li>都没有 → 不启用（纯规则，照样能用）</li>
 * </ol>
 */
@Service
public class AiConfigResolver {

    private static final Logger log = LoggerFactory.getLogger(AiConfigResolver.class);

    public record Effective(boolean enabled, String source, String provider, String baseUrl,
                            String model, String apiKey, String error) {

        public static Effective disabled() {
            return new Effective(false, "none", null, null, null, null, null);
        }
    }

    private final AppProperties props;
    private final AiSettingsRepository repository;
    private final CryptoService crypto;

    public AiConfigResolver(AppProperties props, AiSettingsRepository repository, CryptoService crypto) {
        this.props = props;
        this.repository = repository;
        this.crypto = crypto;
    }

    public Effective resolve() {
        String envKey = System.getenv("AI_API_KEY");
        String envBase = System.getenv("AI_BASE_URL");
        String envModel = System.getenv("AI_MODEL");

        if (envKey != null && !envKey.isBlank() && !"unset".equals(envKey)) {
            String base = envBase != null && !envBase.isBlank() ? envBase : props.ai().baseUrl();
            String model = envModel != null && !envModel.isBlank() ? envModel : props.ai().model();
            return new Effective(true, "env", "env", base, model, envKey, null);
        }

        Optional<AiSettings> row = repository.findById(AiSettings.SINGLETON_ID);
        if (row.isPresent()) {
            AiSettings settings = row.get();
            if (settings.getEncryptedKey() != null && !settings.getEncryptedKey().isBlank()) {
                try {
                    String key = crypto.decrypt(settings.getEncryptedKey());
                    return new Effective(true, "db", settings.getProvider(), settings.getBaseUrl(),
                            settings.getModel(), key, null);
                } catch (Exception e) {
                    log.warn("AI 配置解密失败：{}", e.getMessage());
                    return new Effective(false, "db-error", null, null, null, null,
                            "解密失败，请重新填写 API Key");
                }
            }
        }
        return Effective.disabled();
    }

    public int maxCallsPerScan() {
        return props.ai().maxCallsPerScan();
    }
}
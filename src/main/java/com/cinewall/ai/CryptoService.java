package com.cinewall.ai;

import com.cinewall.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 用来加解密用户填的 API Key。
 *
 * <p>方案：AES-256-GCM，主密钥首次启动时随机生成，存 {@code data/.secret}。
 * 数据库里只留密文，备份/拷库都不会直接暴露 key。
 *
 * <p><b>边界要说清楚</b>：主密钥和数据库在同一台机器上，能拿到整台机器的人仍然解得开。
 * 它防的是"备份泄露 / 误传网盘 / 顺手翻数据库"，不是防本地攻击者。
 */
@Service
public class CryptoService {

    private static final Logger log = LoggerFactory.getLogger(CryptoService.class);
    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;

    public CryptoService(AppProperties props) throws Exception {
        Path dir = Path.of(props.dataDir()).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        Path keyFile = dir.resolve(".secret");

        byte[] raw;
        if (Files.exists(keyFile)) {
            raw = Base64.getDecoder().decode(Files.readString(keyFile, StandardCharsets.UTF_8).trim());
        } else {
            raw = new byte[32];
            new SecureRandom().nextBytes(raw);
            Files.writeString(keyFile, Base64.getEncoder().encodeToString(raw), StandardCharsets.UTF_8);
            log.info("已生成本地主密钥: {}", keyFile);
            restrictPermissions(keyFile);
        }
        if (raw.length != 32) {
            throw new IllegalStateException("data/.secret 长度不对，应为 32 字节");
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public String encrypt(String plain) {
        try {
            byte[] iv = new byte[IV_BYTES];
            new SecureRandom().nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            throw new IllegalStateException("加密失败", e);
        }
    }

    public String decrypt(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        if (!encoded.startsWith(PREFIX)) {
            throw new IllegalArgumentException("密文格式不对");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(encoded.substring(PREFIX.length()));
            byte[] iv = new byte[IV_BYTES];
            byte[] body = new byte[combined.length - IV_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_BYTES);
            System.arraycopy(combined, IV_BYTES, body, 0, body.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(body), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("解密失败（data/.secret 可能被换过）", e);
        }
    }

    /** 尽量把文件权限收紧到只有当前用户可读；Windows 上失败就忽略 */
    private static void restrictPermissions(Path file) {
        try {
            java.util.Set<java.nio.file.attribute.PosixFilePermission> perms =
                    java.util.EnumSet.of(java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE);
            Files.setPosixFilePermissions(file, perms);
        } catch (Exception ignored) {
            // Windows 不支持 POSIX 权限，忽略
        }
    }
}
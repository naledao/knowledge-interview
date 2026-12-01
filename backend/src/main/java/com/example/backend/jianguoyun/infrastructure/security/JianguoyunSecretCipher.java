package com.example.backend.jianguoyun.infrastructure.security;

import com.example.backend.jianguoyun.infrastructure.config.JianguoyunProperties;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 坚果云第三方应用密码落盘加解密组件。
 * 配置了 jianguoyun.webdav.encryption-key 时使用 AES-256-GCM 加密存储，未配置时透明透传。
 */
@Component
public class JianguoyunSecretCipher {
    private static final String PREFIX = "enc:v1:";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH_BYTES = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKey secretKey;

    @Autowired
    public JianguoyunSecretCipher(JianguoyunProperties properties) {
        this(properties.getEncryptionKey());
    }

    /** 使用给定密钥初始化加解密器；留空表示不启用落盘加密。 */
    public JianguoyunSecretCipher(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            this.secretKey = null;
        } else {
            this.secretKey = deriveAes256Key(rawKey);
        }
    }

    /** 加密明文密码；若未配置加密密钥则原样返回。 */
    public String encrypt(String plaintext) {
        if (plaintext == null || plaintext.isBlank() || secretKey == null) {
            return plaintext;
        }
        try {
            byte[] iv = new byte[IV_LENGTH_BYTES];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] cipherBytes = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = ByteBuffer.allocate(iv.length + cipherBytes.length)
                    .put(iv)
                    .put(cipherBytes)
                    .array();
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("坚果云密码加密失败", ex);
        }
    }

    /** 解密已保存的密码；若不带密文前缀则按明文返回。 */
    public String decrypt(String storedValue) {
        if (storedValue == null || storedValue.isBlank() || !storedValue.startsWith(PREFIX)) {
            return storedValue;
        }
        if (secretKey == null) {
            throw new IllegalStateException("数据库中的坚果云应用密码已加密，但未配置 JIANGUOYUN_ENCRYPTION_KEY");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(storedValue.substring(PREFIX.length()));
            if (combined.length <= IV_LENGTH_BYTES) {
                throw new IllegalStateException("坚果云密文格式损坏");
            }
            byte[] iv = new byte[IV_LENGTH_BYTES];
            byte[] cipherBytes = new byte[combined.length - IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH_BYTES);
            System.arraycopy(combined, IV_LENGTH_BYTES, cipherBytes, 0, cipherBytes.length);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("坚果云密码解密失败，请核对 JIANGUOYUN_ENCRYPTION_KEY 配置", ex);
        }
    }

    private static SecretKey deriveAes256Key(String rawKey) {
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = sha256.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", ex);
        }
    }
}
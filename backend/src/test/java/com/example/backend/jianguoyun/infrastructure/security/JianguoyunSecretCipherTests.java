package com.example.backend.jianguoyun.infrastructure.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** 坚果云密码加解密组件单元测试。 */
class JianguoyunSecretCipherTests {

    @Test
    void encryptsAndDecryptsWithAesGcmWhenKeyConfigured() {
        JianguoyunSecretCipher cipher = new JianguoyunSecretCipher("jianguoyun-secret-key");
        String enc1 = cipher.encrypt("app-password-abc");
        String enc2 = cipher.encrypt("app-password-abc");

        assertTrue(enc1.startsWith("enc:v1:"));
        assertNotEquals(enc1, enc2);
        assertEquals("app-password-abc", cipher.decrypt(enc1));
        assertEquals("app-password-abc", cipher.decrypt(enc2));
    }

    @Test
    void passesThroughPlaintextWhenKeyIsBlank() {
        JianguoyunSecretCipher cipher = new JianguoyunSecretCipher("");
        assertEquals("plain-pass", cipher.encrypt("plain-pass"));
        assertEquals("plain-pass", cipher.decrypt("plain-pass"));
    }
}
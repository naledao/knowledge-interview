package com.example.backend.jianguoyun;

import static org.junit.jupiter.api.Assertions.*;

import com.example.backend.jianguoyun.application.JianguoyunFileApplicationService;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 坚果云真实上传手动联调测试。
 * 直接复用数据库里已保存的坚果云 WebDAV 凭据，只需填入本地文件地址即可发起真实上传。
 *
 * <p>使用方式（二选一）：
 * <ol>
 *   <li>在 IDEA 中直接修改下方 {@link #LOCAL_FILE_PATH}（以及可选的 {@link #REMOTE_DIRECTORY}）后点击运行。</li>
 *   <li>在命令行运行：{@code .\mvnw.cmd test -Dexec.skip=true -Dtest=JianguoyunFileUploadManualTest "-Djianguoyun.test.filePath=C:\path\to\file.txt"}</li>
 * </ol>
 */
@SpringBootTest
class JianguoyunFileUploadManualTest {
    /** 在 IDEA 中手工测试时，可直接把本地文件绝对路径填到这里（例如 C:\Users\你的用户名\Desktop\test.txt）。 */
    private static final String LOCAL_FILE_PATH = "";
    /** 可选：上传到坚果云工作目录下的子目录（留空则直接传到工作目录根目录）。 */
    private static final String REMOTE_DIRECTORY = "manual-test";
    /** 目标文件已存在时是否允许覆盖。 */
    private static final boolean OVERWRITE = true;

    @Autowired
    private JianguoyunFileApplicationService fileApplicationService;

    @Test
    void uploadLocalFileToJianguoyun() {
        String filePath = resolveParam("jianguoyun.test.filePath", "JIANGUOYUN_TEST_FILE_PATH", LOCAL_FILE_PATH);
        String directory = resolveParam("jianguoyun.test.directory", "JIANGUOYUN_TEST_DIRECTORY", REMOTE_DIRECTORY);
        String overwriteRaw = resolveParam("jianguoyun.test.overwrite", "JIANGUOYUN_TEST_OVERWRITE", String.valueOf(OVERWRITE));
        boolean overwrite = Boolean.parseBoolean(overwriteRaw);

        Assumptions.assumeTrue(
                filePath != null && !filePath.isBlank(),
                "未配置本地文件地址：请填写 LOCAL_FILE_PATH 或通过 -Djianguoyun.test.filePath=... 指定后运行"
        );

        Path localPath = Path.of(filePath.trim());
        assertTrue(Files.isRegularFile(localPath), "指定的本地文件不存在或不是常规文件：" + localPath.toAbsolutePath());

        // 调用通用上传方法，自动读取数据库中的坚果云凭据并上传到 WebDAV
        JianguoyunUploadResult result = fileApplicationService.upload(directory, localPath, overwrite);

        System.out.println("========== 坚果云上传成功 ==========");
        System.out.println("本地文件   : " + localPath.toAbsolutePath());
        System.out.println("远程路径   : " + result.remotePath());
        System.out.println("相对路径   : " + result.relativePath());
        System.out.println("WebDAV地址 : " + result.remoteUrl());
        System.out.println("文件名     : " + result.fileName());
        System.out.println("MIME类型   : " + result.contentType());
        System.out.println("文件大小   : " + result.sizeBytes() + " bytes");
        System.out.println("HTTP状态码 : " + result.statusCode() + (result.created() ? " (新建)" : " (覆盖)"));
        System.out.println("ETag       : " + result.etag());
        System.out.println("上传时间   : " + result.uploadedAt());
        System.out.println("===================================");

        assertNotNull(result);
        assertFalse(result.remotePath().isBlank());
        assertTrue(result.statusCode() == 201 || result.statusCode() == 204 || result.statusCode() == 200);
    }

    /** 优先读取 JVM 系统属性，其次读取环境变量，最后回退到类内常量。 */
    private static String resolveParam(String sysProp, String envName, String fallback) {
        String prop = System.getProperty(sysProp);
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        String env = System.getenv(envName);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        return fallback;
    }
}
package com.example.backend.jianguoyun.application;

import com.example.backend.jianguoyun.application.dto.JianguoyunSaveResult;
import com.example.backend.jianguoyun.application.dto.SaveJianguoyunConfigCommand;
import com.example.backend.jianguoyun.domain.gateway.JianguoyunWebDavGateway;
import com.example.backend.jianguoyun.domain.model.JianguoyunAccountConfig;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthException.ErrorCode;
import com.example.backend.jianguoyun.domain.model.JianguoyunAuthStatus;
import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.repository.JianguoyunAccountConfigRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 坚果云 WebDAV 认证与配置应用服务。
 * 编排状态查询、连通性测试、凭据保存与工作目录初始化，并对外提供已认证凭据。
 */
@Service
public class JianguoyunAuthApplicationService {
    private final JianguoyunAccountConfigRepository repository;
    private final JianguoyunWebDavGateway webDavGateway;
    private final Clock clock;

    @Autowired
    public JianguoyunAuthApplicationService(
            JianguoyunAccountConfigRepository repository,
            JianguoyunWebDavGateway webDavGateway
    ) {
        this(repository, webDavGateway, Clock.systemUTC());
    }

    /** 供单元测试注入可控时钟的构造器。 */
    JianguoyunAuthApplicationService(
            JianguoyunAccountConfigRepository repository,
            JianguoyunWebDavGateway webDavGateway,
            Clock clock
    ) {
        this.repository = Objects.requireNonNull(repository, "repository 不能为空");
        this.webDavGateway = Objects.requireNonNull(webDavGateway, "webDavGateway 不能为空");
        this.clock = Objects.requireNonNull(clock, "clock 不能为空");
    }

    /** 查询当前坚果云绑定状态与配置摘要（不含应用密码明文）。 */
    public JianguoyunAuthStatus getStatus() {
        return repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY)
                .map(JianguoyunAccountConfig::toStatusView)
                .orElseGet(JianguoyunAuthStatus::disconnected);
    }

    /**
     * 测试坚果云 WebDAV 连通性。
     * 若传入参数，则用传入参数测试（appPassword 留空时回退复用已保存的密码）；未传参数则直接测试已保存凭据。
     */
    public JianguoyunConnectionCheckResult testConnection(SaveJianguoyunConfigCommand command) {
        Optional<JianguoyunAccountConfig> existing = repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY);
        JianguoyunCredential credential = resolveCredential(command, existing.orElse(null));
        JianguoyunConnectionCheckResult result = webDavGateway.verifyAndPrepare(credential, false);

        // 若本次测试的是已保存账号，则顺带刷新最近校验时间
        if (existing.isPresent() && isSameTarget(existing.get().credential(), credential)) {
            Instant now = clock.instant();
            JianguoyunAccountConfig refreshed = JianguoyunAccountConfig.createOrUpdate(existing.get(), credential, now, now);
            repository.save(refreshed);
        }
        return result;
    }

    /**
     * 校验坚果云 WebDAV 认证与权限并持久化保存配置。
     * 认证通过后会自动确保目标工作目录存在。
     */
    public JianguoyunSaveResult saveAndConnect(SaveJianguoyunConfigCommand command) {
        if (command == null) {
            throw new JianguoyunAuthException(ErrorCode.INVALID_CONFIG, "配置请求不能为空");
        }
        Optional<JianguoyunAccountConfig> existing = repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY);
        JianguoyunCredential credential = resolveCredential(command, existing.orElse(null));
        JianguoyunConnectionCheckResult verification = webDavGateway.verifyAndPrepare(credential, true);

        Instant now = clock.instant();
        JianguoyunAccountConfig saved = JianguoyunAccountConfig.createOrUpdate(existing.orElse(null), credential, now, now);
        repository.save(saved);
        return new JianguoyunSaveResult(saved.toStatusView(), verification);
    }

    /** 解绑当前坚果云账号并清除本地持久化配置。 */
    public void disconnect() {
        repository.deleteByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY);
    }

    /** 获取当前已保存的坚果云连接凭据，供后续文件上传/下载/同步服务直接调用。 */
    public JianguoyunCredential requireActiveCredential() {
        return repository.findByConfigKey(JianguoyunAccountConfig.DEFAULT_CONFIG_KEY)
                .map(JianguoyunAccountConfig::credential)
                .orElseThrow(() -> new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未配置坚果云 WebDAV 连接，请先完成认证"));
    }

    private JianguoyunCredential resolveCredential(SaveJianguoyunConfigCommand command, JianguoyunAccountConfig existing) {
        if (command == null) {
            if (existing == null) {
                throw new JianguoyunAuthException(ErrorCode.NOT_CONNECTED, "尚未配置坚果云 WebDAV 连接，请先填写账号与应用密码");
            }
            return existing.credential();
        }
        String serverUrl = isBlank(command.serverUrl())
                ? (existing != null ? existing.credential().serverUrl() : JianguoyunCredential.DEFAULT_SERVER_URL)
                : command.serverUrl();
        String username = isBlank(command.username())
                ? (existing != null ? existing.credential().username() : "")
                : command.username();
        String appPassword = isBlank(command.appPassword())
                ? (existing != null ? existing.credential().appPassword() : "")
                : command.appPassword();
        String basePath = isBlank(command.basePath())
                ? (existing != null ? existing.credential().basePath() : JianguoyunCredential.DEFAULT_BASE_PATH)
                : command.basePath();
        return new JianguoyunCredential(serverUrl, username, appPassword, basePath);
    }

    private static boolean isSameTarget(JianguoyunCredential left, JianguoyunCredential right) {
        return Objects.equals(left.serverUrl(), right.serverUrl())
                && Objects.equals(left.username(), right.username())
                && Objects.equals(left.appPassword(), right.appPassword());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
package com.example.backend.jianguoyun.domain.repository;

import com.example.backend.jianguoyun.domain.model.JianguoyunAccountConfig;
import java.util.Optional;

/** 坚果云账号配置领域仓储接口，隔离具体持久化实现。 */
public interface JianguoyunAccountConfigRepository {
    /** 按配置键查询已保存的坚果云账号配置。 */
    Optional<JianguoyunAccountConfig> findByConfigKey(String configKey);

    /** 保存或覆盖更新坚果云账号配置。 */
    void save(JianguoyunAccountConfig config);

    /** 删除指定配置键对应的坚果云账号配置。 */
    void deleteByConfigKey(String configKey);
}
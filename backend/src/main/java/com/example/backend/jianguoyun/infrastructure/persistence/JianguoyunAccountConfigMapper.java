package com.example.backend.jianguoyun.infrastructure.persistence;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 坚果云账号配置 MyBatis Mapper。 */
@Mapper
public interface JianguoyunAccountConfigMapper {
    @Select("SELECT id, config_key AS configKey, server_url AS serverUrl, username, app_password AS appPassword, "
            + "base_path AS basePath, last_verified_at AS lastVerifiedAt, created_at AS createdAt, updated_at AS updatedAt "
            + "FROM jianguoyun_auth_config WHERE config_key = #{configKey}")
    JianguoyunAccountConfigRow findByConfigKey(@Param("configKey") String configKey);

    @Insert("INSERT INTO jianguoyun_auth_config "
            + "(config_key, server_url, username, app_password, base_path, last_verified_at, created_at, updated_at) "
            + "VALUES (#{configKey}, #{serverUrl}, #{username}, #{appPassword}, #{basePath}, #{lastVerifiedAt}, #{createdAt}, #{updatedAt}) "
            + "ON DUPLICATE KEY UPDATE "
            + "server_url = VALUES(server_url), "
            + "username = VALUES(username), "
            + "app_password = VALUES(app_password), "
            + "base_path = VALUES(base_path), "
            + "last_verified_at = VALUES(last_verified_at), "
            + "updated_at = VALUES(updated_at)")
    int upsert(JianguoyunAccountConfigRow row);

    @Delete("DELETE FROM jianguoyun_auth_config WHERE config_key = #{configKey}")
    int deleteByConfigKey(@Param("configKey") String configKey);
}
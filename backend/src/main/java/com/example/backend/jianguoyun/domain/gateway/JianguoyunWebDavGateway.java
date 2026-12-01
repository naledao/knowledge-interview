package com.example.backend.jianguoyun.domain.gateway;

import com.example.backend.jianguoyun.domain.model.JianguoyunConnectionCheckResult;
import com.example.backend.jianguoyun.domain.model.JianguoyunCredential;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadFile;
import com.example.backend.jianguoyun.domain.model.JianguoyunUploadResult;

/** 坚果云 WebDAV 网关端口：负责连通性认证校验、工作目录初始化与文件上传。 */
public interface JianguoyunWebDavGateway {
    /**
     * 校验坚果云 WebDAV 账号与第三方应用密码是否有效。
     * 若 ensureBasePath 为 true，则在认证成功后确保目标同步目录存在（不存在时逐级创建）。
     */
    JianguoyunConnectionCheckResult verifyAndPrepare(JianguoyunCredential credential, boolean ensureBasePath);

    /**
     * 将文件上传到坚果云 WebDAV 目标路径，必要时自动逐级创建父目录。
     *
     * @param credential 坚果云 WebDAV 连接凭据
     * @param file       待上传文件值对象
     * @return 上传结果元数据
     */
    JianguoyunUploadResult uploadFile(JianguoyunCredential credential, JianguoyunUploadFile file);
}
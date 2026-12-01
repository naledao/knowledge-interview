package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;

/**
 * 坚果云文件上传结果值对象。
 * 返回远程绝对路径、工作目录相对路径、WebDAV 资源地址、文件大小、ETag 与上传时间。
 */
public record JianguoyunUploadResult(
        String remotePath,
        String relativePath,
        String remoteUrl,
        String fileName,
        String contentType,
        long sizeBytes,
        String etag,
        int statusCode,
        boolean created,
        Instant uploadedAt
) {
}
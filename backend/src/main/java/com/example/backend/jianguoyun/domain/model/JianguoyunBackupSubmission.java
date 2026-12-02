package com.example.backend.jianguoyun.domain.model;

import java.time.Instant;

/**
 * 数据库备份任务提交结果值对象。
 * 备份在后台串行执行，提交即返回，因此这里只描述任务是否已被受理，不包含备份文件信息。
 *
 * @param status            受理状态，固定为 ACCEPTED
 * @param pendingTasksAhead 提交时排在本任务之前（含正在执行）的备份任务数
 * @param submittedAt       提交时间
 * @param message           面向调用方的说明
 */
public record JianguoyunBackupSubmission(
        String status,
        int pendingTasksAhead,
        Instant submittedAt,
        String message
) {
}
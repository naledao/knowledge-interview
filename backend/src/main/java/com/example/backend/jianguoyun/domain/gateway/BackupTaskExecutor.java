package com.example.backend.jianguoyun.domain.gateway;

/**
 * 数据库备份任务串行执行网关（领域端口）。
 * 约定提交的任务按提交顺序严格串行执行，同一时刻最多只有一个备份任务在运行；
 * 提交后立即返回，不等待任务执行结果；具体的线程池实现由基础设施层提供。
 */
public interface BackupTaskExecutor {
    /**
     * 提交一个备份任务并立即返回。
     *
     * @param task 待执行的备份任务，任务内部需自行处理异常
     * @throws com.example.backend.jianguoyun.domain.model.JianguoyunAuthException 排队已满（BACKUP_BUSY）时抛出
     */
    void execute(Runnable task);

    /** 返回当前正在执行与排队等待的任务总数，用于告知调用方前面还有多少任务。 */
    int pendingTaskCount();
}
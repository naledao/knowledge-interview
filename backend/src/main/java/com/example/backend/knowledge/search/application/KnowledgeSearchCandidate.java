package com.example.backend.knowledge.search.application;

/**
 * 数据库初筛命中的候选记录。
 */
public record KnowledgeSearchCandidate(
        KnowledgeSearchKind kind,
        long id,
        String title,
        String body,
        int bodyOffset,
        int bodyLength,
        String breadcrumb,
        String entryType,
        String summary,
        boolean starred,
        boolean pinned) {
    /** 兼容既有测试的七参数构造器。 */
    public KnowledgeSearchCandidate(KnowledgeSearchKind kind, long id, String title, String body,
                                    int bodyOffset, int bodyLength, String breadcrumb) {
        this(kind, id, title, body, bodyOffset, bodyLength, breadcrumb, null, null, false, false);
    }
}

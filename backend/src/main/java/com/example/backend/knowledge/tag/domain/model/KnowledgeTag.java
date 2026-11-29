package com.example.backend.knowledge.tag.domain.model;

import java.time.LocalDateTime;

/** 知识标签领域模型：用于跨分类、跨专题横向归类知识条目。 */
public record KnowledgeTag(Long id, String name, String color, long entryCount, LocalDateTime createdAt) {
    public KnowledgeTag {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("标签名称不能为空");
        name = name.trim();
        if (name.length() > 64) throw new IllegalArgumentException("标签名称不能超过64个字符");
        if (color != null && color.isBlank()) color = null;
        if (entryCount < 0) entryCount = 0;
    }
}

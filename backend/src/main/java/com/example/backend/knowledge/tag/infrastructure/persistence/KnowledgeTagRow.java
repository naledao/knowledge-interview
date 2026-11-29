package com.example.backend.knowledge.tag.infrastructure.persistence;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.time.LocalDateTime;

/** 知识标签 MyBatis 持久化对象。 */
public class KnowledgeTagRow {
    private Long id;
    private String name;
    private String color;
    private Long entryCount;
    private LocalDateTime createdAt;

    public KnowledgeTag toDomain() {
        return new KnowledgeTag(id, name, color, entryCount == null ? 0L : entryCount, createdAt);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public Long getEntryCount() { return entryCount; }
    public void setEntryCount(Long entryCount) { this.entryCount = entryCount; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}

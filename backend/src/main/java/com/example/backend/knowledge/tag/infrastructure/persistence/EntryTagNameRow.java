package com.example.backend.knowledge.tag.infrastructure.persistence;

/** 条目与标签名称映射行，用于批量装配条目列表标签。 */
public class EntryTagNameRow {
    private Long entryId;
    private String tagName;

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }
    public String getTagName() { return tagName; }
    public void setTagName(String tagName) { this.tagName = tagName; }
}

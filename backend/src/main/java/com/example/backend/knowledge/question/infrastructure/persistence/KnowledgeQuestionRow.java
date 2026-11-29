package com.example.backend.knowledge.question.infrastructure.persistence;

import com.example.backend.knowledge.question.domain.model.KnowledgeQuestion;
import java.time.LocalDateTime;
import java.util.List;

/** MyBatis 持久化对象，对应 knowledge_question 表，与领域模型隔离。 */
public class KnowledgeQuestionRow {
    private Long id;
    private Long topicId;
    private String questionText;
    private String answerText;
    private String entryType;
    private String summary;
    private String sourceUrl;
    private Boolean starred;
    private Boolean pinned;
    private Integer sortOrder;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public KnowledgeQuestionRow() { }

    public KnowledgeQuestionRow(KnowledgeQuestion question) {
        this.id = question.id();
        this.topicId = question.topicId();
        this.questionText = question.questionText();
        this.answerText = question.answerText();
        this.entryType = question.entryType();
        this.summary = question.summary();
        this.sourceUrl = question.sourceUrl();
        this.starred = question.starred();
        this.pinned = question.pinned();
        this.sortOrder = question.sortOrder();
        this.createdAt = question.createdAt();
        this.updatedAt = question.updatedAt();
    }

    public KnowledgeQuestion toDomain() {
        return new KnowledgeQuestion(id, topicId, questionText, answerText, entryType, summary, sourceUrl,
                Boolean.TRUE.equals(starred), Boolean.TRUE.equals(pinned), List.of(),
                sortOrder == null ? 0 : sortOrder, createdAt, updatedAt);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTopicId() { return topicId; }
    public void setTopicId(Long topicId) { this.topicId = topicId; }
    public String getQuestionText() { return questionText; }
    public void setQuestionText(String questionText) { this.questionText = questionText; }
    public String getAnswerText() { return answerText; }
    public void setAnswerText(String answerText) { this.answerText = answerText; }
    public String getEntryType() { return entryType; }
    public void setEntryType(String entryType) { this.entryType = entryType; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }
    public Boolean getStarred() { return starred; }
    public void setStarred(Boolean starred) { this.starred = starred; }
    public Boolean getPinned() { return pinned; }
    public void setPinned(Boolean pinned) { this.pinned = pinned; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}

-- 知识标签表：支持跨分类、跨专题横向归类
CREATE TABLE IF NOT EXISTS knowledge_tag (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    name VARCHAR(64) NOT NULL COMMENT '标签名称，全局唯一',
    color VARCHAR(32) NULL COMMENT '标签展示色，可选',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_tag_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识标签表';

-- 知识条目与标签多对多关联表
CREATE TABLE IF NOT EXISTS knowledge_entry_tag (
    entry_id BIGINT UNSIGNED NOT NULL COMMENT '知识条目ID，关联 knowledge_question.id',
    tag_id BIGINT UNSIGNED NOT NULL COMMENT '标签ID，关联 knowledge_tag.id',
    PRIMARY KEY (entry_id, tag_id),
    KEY idx_tag_entry (tag_id, entry_id),
    CONSTRAINT fk_entry_tag_entry FOREIGN KEY (entry_id) REFERENCES knowledge_question (id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_entry_tag_tag FOREIGN KEY (tag_id) REFERENCES knowledge_tag (id) ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识条目与标签关联表';

-- 扩展知识条目元数据：条目类型、摘要、来源链接、星标收藏与专题置顶
ALTER TABLE knowledge_question
    ADD COLUMN entry_type VARCHAR(32) NOT NULL DEFAULT 'note' COMMENT '条目类型：note(知识笔记)、qa(自测问答)、guide(实践指南/踩坑)、cheatsheet(速查清单)' AFTER answer_text,
    ADD COLUMN summary VARCHAR(500) NULL COMMENT '简短摘要，用于列表与搜索预览' AFTER entry_type,
    ADD COLUMN source_url VARCHAR(512) NULL COMMENT '知识来源链接' AFTER summary,
    ADD COLUMN starred TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否星标收藏：0 否，1 是' AFTER source_url,
    ADD COLUMN pinned TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否在专题内置顶：0 否，1 是' AFTER starred,
    ADD KEY idx_question_type (entry_type),
    ADD KEY idx_question_starred (starred, updated_at);

-- 存量标题包含问号的条目自动归类为自测问答，其余保持默认知识笔记，确保零数据损失
UPDATE knowledge_question
SET entry_type = 'qa'
WHERE question_text LIKE '%?%' OR question_text LIKE '%？%';

-- 扩展知识条目摘要容量，保留已有数据及可空属性。
ALTER TABLE knowledge_question
    MODIFY COLUMN summary TEXT NULL COMMENT '摘要，用于列表与搜索预览';

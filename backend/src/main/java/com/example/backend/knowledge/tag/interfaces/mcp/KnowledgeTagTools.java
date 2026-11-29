package com.example.backend.knowledge.tag.interfaces.mcp;

import com.example.backend.knowledge.tag.application.KnowledgeTagApplicationService;
import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

/** 面向 AI Agent 的知识标签查询工具。 */
@Component
public class KnowledgeTagTools {
    private final KnowledgeTagApplicationService service;

    public KnowledgeTagTools(KnowledgeTagApplicationService service) {
        this.service = service;
    }

    @McpTool(name = "list_knowledge_tags", description = "列出知识库中全部标签及其关联条目数量，按热度排序；打标前可先查询并复用已有标签")
    public List<KnowledgeTag> list() {
        return service.listAll();
    }
}

package com.example.backend.knowledge.tag.interfaces.mcp;

import com.example.backend.knowledge.tag.application.KnowledgeTagApplicationService;
import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/** 面向 AI Agent 的知识标签工具：查询、创建、修改、删除与合并。 */
@Component
public class KnowledgeTagTools {
    private final KnowledgeTagApplicationService service;

    public KnowledgeTagTools(KnowledgeTagApplicationService service) {
        this.service = service;
    }

    @McpTool(name = "list_knowledge_tags", description = "列出知识库中全部标签及其关联条目数量，按热度排序；打标前可先查询并复用已有标签")
    // MCP 工具：列出全部标签（不分页）。
    public List<KnowledgeTag> list() {
        return service.listAll();
    }

    @McpTool(name = "get_knowledge_tag", description = "根据标签ID查询单个标签及其关联条目数量")
    // MCP 工具：查询单个标签。
    public KnowledgeTag get(@McpToolParam(description = "标签ID", required = true) long id) {
        return service.get(id);
    }

    @McpTool(name = "create_knowledge_tag", description = "创建一个空标签；标签名全局唯一，已存在时拒绝。通常无需单独创建：创建或更新条目时传入 tags，缺失的标签会自动创建")
    // MCP 工具：创建标签。
    public KnowledgeTag create(
            @McpToolParam(description = "标签名称，最多64字符", required = true) String name,
            @McpToolParam(description = "标签展示色，可选，最多32字符", required = false) String color) {
        return service.create(name, color);
    }

    @McpTool(name = "update_knowledge_tag", description = "修改标签名称或展示色，所有关联条目同步生效；名称与其他标签重复时拒绝，此时应使用 merge_knowledge_tags 合并")
    // MCP 工具：修改标签。
    public KnowledgeTag update(
            @McpToolParam(description = "标签ID", required = true) long id,
            @McpToolParam(description = "新的标签名称，不传则保留原名称", required = false) String name,
            @McpToolParam(description = "新的展示色，不传则保留，传空字符串可清除", required = false) String color) {
        return service.update(id, name, color);
    }

    @McpTool(name = "delete_knowledge_tag", description = "删除指定标签；标签仍被条目使用时拒绝删除，请先用 merge_knowledge_tags 合并或调整条目标签")
    // MCP 工具：删除标签。
    public boolean delete(@McpToolParam(description = "标签ID", required = true) long id) {
        return service.delete(id);
    }

    @McpTool(name = "merge_knowledge_tags", description = "把源标签合并到目标标签：源标签关联的全部条目改为关联目标标签（已关联的自动去重），然后删除源标签；用于收敛重复或近义标签，返回合并后的目标标签")
    // MCP 工具：合并标签。
    public KnowledgeTag merge(
            @McpToolParam(description = "源标签ID，合并后会被删除", required = true) long sourceId,
            @McpToolParam(description = "目标标签ID，保留", required = true) long targetId) {
        return service.merge(sourceId, targetId);
    }
}
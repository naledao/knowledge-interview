package com.example.backend.knowledge.organization.interfaces.mcp;

import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import io.modelcontextprotocol.spec.McpSchema.PromptMessage;
import io.modelcontextprotocol.spec.McpSchema.Role;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** 通过 MCP Prompts 和 Tools 向 Agent 提供同一份知识整理规范，不执行知识整理或数据库操作。 */
@Component
public class KnowledgeOrganizePrompt {
    private final String rules;

    /** 从 classpath 读取规则，保证规则与 MCP 服务一起打包部署。 */
    public KnowledgeOrganizePrompt() {
        try (var input = new ClassPathResource("prompts/knowledge-organize.md").getInputStream()) {
            this.rules = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("无法读取知识整理提示词资源", ex);
        }
    }

    /** 为不支持 MCP Prompts 的客户端提供只读工具入口，与提示词共用同一份规则。 */
    @McpTool(name = "get_knowledge_organize_rules", description = "整理知识前调用此只读工具获取完整知识整理规范；等价于 organize_knowledge 提示词，不修改数据。")
    public String getKnowledgeOrganizeRules() {
        return rules;
    }

    /** 客户端通过 prompts/get 获取完整规范，由 Agent 决定如何整理。 */
    @McpPrompt(name = "organize_knowledge", title = "知识整理规范", description = "按领域分类→知识专题→知识条目(note/qa/guide/cheatsheet)+标签整理个人知识库，题干、摘要和正文使用浅色主题 HTML/CSS/JS")
    public GetPromptResult organizeKnowledge() {
        return GetPromptResult.builder(List.of(
                new PromptMessage(Role.USER, TextContent.builder(rules).build())))
                .description("knowledge-mcp 知识整理规范")
                .build();
    }
}

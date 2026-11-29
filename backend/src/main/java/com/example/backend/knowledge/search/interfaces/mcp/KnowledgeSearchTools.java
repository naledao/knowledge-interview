package com.example.backend.knowledge.search.interfaces.mcp;

import com.example.backend.knowledge.search.application.KnowledgeSearchResult;
import com.example.backend.knowledge.search.application.KnowledgeSearchService;
import com.example.backend.knowledge.shared.domain.model.PageRequest;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

/** 向 AI Agent 提供知识库关键词搜索，复用现有搜索应用服务。 */
@Component
public class KnowledgeSearchTools {
    private final KnowledgeSearchService service;

    public KnowledgeSearchTools(KnowledgeSearchService service) {
        this.service = service;
    }

    /** 兼容既有 Java 调用方的四参数重载（非 MCP 工具）。 */
    public KnowledgeSearchResult search(String keyword, String type, Integer pageNum, Integer pageSize) {
        return search(keyword, type, pageNum, pageSize, null, null, null);
    }

    /** 搜索分类、专题、知识条目及正文，支持按条目类型、标签与星标过滤，每页最多六条。 */
    @McpTool(name = "search_knowledge", description = "按关键词搜索知识库分类、专题、知识条目及正文，支持空格分隔的多个关键词（AND 匹配）与按 entryType/tag/starred 组合过滤；默认每页6条、最多6条。创建条目前优先搜索已有内容避免重复。")
    public KnowledgeSearchResult search(
            @McpToolParam(description = "搜索关键词，必填，最多100字符；多个关键词用空格分隔", required = true) String keyword,
            @McpToolParam(description = "搜索类型：all、category、topic、question，默认all", required = false) String type,
            @McpToolParam(description = "页码，从1开始，默认1", required = false) Integer pageNum,
            @McpToolParam(description = "每页条数，默认6，最大6", required = false) Integer pageSize,
            @McpToolParam(description = "可选条目类型过滤：note、qa、guide、cheatsheet", required = false) String entryType,
            @McpToolParam(description = "可选标签名称过滤（精确匹配标签名）", required = false) String tag,
            @McpToolParam(description = "可选星标过滤：true 仅查已收藏条目", required = false) Boolean starred) {
        PageRequest page = PageRequest.of(pageNum, pageSize);
        if (entryType == null && tag == null && starred == null) {
            return service.search(keyword, type, page.pageNum(), page.pageSize());
        }
        return service.search(keyword, "keyword", type, entryType, tag, starred, page.pageNum(), page.pageSize());
    }
}

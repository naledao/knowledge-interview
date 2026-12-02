package com.example.backend.knowledge.tag.interfaces.mcp;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.knowledge.tag.application.KnowledgeTagApplicationService;
import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 知识标签 MCP 工具单元测试：仅验证参数委托给应用服务。 */
class KnowledgeTagToolsTests {
    private final KnowledgeTagApplicationService service = mock(KnowledgeTagApplicationService.class);
    private final KnowledgeTagTools tools = new KnowledgeTagTools(service);
    private final KnowledgeTag tag = new KnowledgeTag(1L, "java", null, 2L, LocalDateTime.of(2026, 12, 2, 0, 0));

    @Test
    void listIsNotPaged() {
        when(service.listAll()).thenReturn(List.of(tag));

        assertSame(tag, tools.list().get(0));
    }

    @Test
    void writeToolsDelegateToService() {
        when(service.create("java", "red")).thenReturn(tag);
        when(service.update(1L, "jdk", null)).thenReturn(tag);
        when(service.merge(1L, 2L)).thenReturn(tag);

        assertSame(tag, tools.create("java", "red"));
        assertSame(tag, tools.update(1L, "jdk", null));
        assertSame(tag, tools.merge(1L, 2L));
        tools.delete(3L);

        verify(service).delete(3L);
    }
}
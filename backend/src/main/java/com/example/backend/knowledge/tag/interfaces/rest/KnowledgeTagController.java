package com.example.backend.knowledge.tag.interfaces.rest;

import com.example.backend.knowledge.tag.application.KnowledgeTagApplicationService;
import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 知识标签只读接口：返回全部标签及关联条目数，按热度降序排列。 */
@RestController
@RequestMapping("/api")
public class KnowledgeTagController {
    private final KnowledgeTagApplicationService tags;

    public KnowledgeTagController(KnowledgeTagApplicationService tags) {
        this.tags = tags;
    }

    @GetMapping("/tags")
    public List<KnowledgeTag> listTags() {
        return tags.listAll();
    }
}

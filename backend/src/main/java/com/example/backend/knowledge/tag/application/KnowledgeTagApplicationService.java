package com.example.backend.knowledge.tag.application;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import com.example.backend.knowledge.tag.domain.repository.KnowledgeTagRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 知识标签应用服务：负责标签列表查询与标签名称规范化。 */
@Service
public class KnowledgeTagApplicationService {
    public static final int MAX_TAG_LENGTH = 64;
    public static final int MAX_TAGS_PER_ENTRY = 20;

    private final KnowledgeTagRepository repository;

    public KnowledgeTagApplicationService(KnowledgeTagRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<KnowledgeTag> listAll() {
        return repository.findAllWithCount();
    }

    /** 清洗并去重标签名列表；入参为 null 时返回 null（用于更新时区分“未提供”与“清空”）。 */
    public static List<String> normalizeTagNames(List<String> raw) {
        if (raw == null) {
            return null;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : raw) {
            if (item == null) continue;
            String trimmed = item.trim();
            if (trimmed.isEmpty()) continue;
            if (trimmed.length() > MAX_TAG_LENGTH) {
                throw new IllegalArgumentException("单个标签长度不能超过 " + MAX_TAG_LENGTH + " 个字符: " + trimmed);
            }
            normalized.add(trimmed);
            if (normalized.size() > MAX_TAGS_PER_ENTRY) {
                throw new IllegalArgumentException("单个条目最多关联 " + MAX_TAGS_PER_ENTRY + " 个标签");
            }
        }
        return List.copyOf(normalized);
    }
}

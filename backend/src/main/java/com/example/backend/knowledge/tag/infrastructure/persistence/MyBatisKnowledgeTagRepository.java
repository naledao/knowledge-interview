package com.example.backend.knowledge.tag.infrastructure.persistence;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import com.example.backend.knowledge.tag.domain.repository.KnowledgeTagRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/** 知识标签仓储 MyBatis 实现。 */
@Repository
public class MyBatisKnowledgeTagRepository implements KnowledgeTagRepository {
    private final KnowledgeTagMapper mapper;

    public MyBatisKnowledgeTagRepository(KnowledgeTagMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<KnowledgeTag> findAllWithCount() {
        return mapper.findAllWithCount().stream().map(KnowledgeTagRow::toDomain).toList();
    }

    @Override
    public Map<Long, List<String>> findTagNamesByEntryIds(List<Long> entryIds) {
        if (entryIds == null || entryIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> grouped = new LinkedHashMap<>();
        for (EntryTagNameRow row : mapper.findTagNamesByEntryIds(entryIds)) {
            grouped.computeIfAbsent(row.getEntryId(), key -> new ArrayList<>()).add(row.getTagName());
        }
        return grouped;
    }

    @Override
    public List<String> findTagNamesByEntryId(long entryId) {
        return mapper.findTagNamesByEntryId(entryId);
    }

    @Override
    public void replaceEntryTags(long entryId, List<String> tagNames) {
        mapper.deleteEntryTags(entryId);
        if (tagNames == null || tagNames.isEmpty()) {
            return;
        }
        for (String name : tagNames) {
            mapper.insertIgnoreTag(name);
            Long tagId = mapper.findIdByName(name);
            if (tagId != null) {
                mapper.insertEntryTag(entryId, tagId);
            }
        }
    }
}

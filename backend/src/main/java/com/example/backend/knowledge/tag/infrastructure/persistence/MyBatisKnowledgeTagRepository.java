package com.example.backend.knowledge.tag.infrastructure.persistence;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import com.example.backend.knowledge.tag.domain.repository.KnowledgeTagRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    public Optional<KnowledgeTag> findById(long id) {
        return Optional.ofNullable(mapper.findWithCountById(id)).map(KnowledgeTagRow::toDomain);
    }

    @Override
    public Optional<KnowledgeTag> findByName(String name) {
        return Optional.ofNullable(mapper.findWithCountByName(name)).map(KnowledgeTagRow::toDomain);
    }

    @Override
    public KnowledgeTag create(String name, String color) {
        mapper.insertTag(name, color);
        return findByName(name).orElseThrow(() -> new IllegalStateException("标签创建失败: " + name));
    }

    @Override
    public void update(long id, String name, String color) {
        mapper.updateTag(id, name, color);
    }

    @Override
    public void deleteById(long id) {
        mapper.deleteTagById(id);
    }

    @Override
    public void mergeInto(long sourceId, long targetId) {
        // 先迁移关联（INSERT IGNORE 自动去重），再删除源标签，其残留关联由外键级联清理
        mapper.moveEntryTags(sourceId, targetId);
        mapper.deleteTagById(sourceId);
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

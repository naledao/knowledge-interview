package com.example.backend.knowledge.tag.domain.repository;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.util.List;
import java.util.Map;

/** 知识标签仓储接口。 */
public interface KnowledgeTagRepository {
    /** 查询全部标签及关联条目数，按热度降序、主键升序。 */
    List<KnowledgeTag> findAllWithCount();

    /** 批量查询多个条目的标签名列表，避免 N+1 查询。 */
    Map<Long, List<String>> findTagNamesByEntryIds(List<Long> entryIds);

    /** 查询单个条目的标签名列表。 */
    List<String> findTagNamesByEntryId(long entryId);

    /** 替换指定条目的标签集合，缺失的标签会自动创建。 */
    void replaceEntryTags(long entryId, List<String> tagNames);
}

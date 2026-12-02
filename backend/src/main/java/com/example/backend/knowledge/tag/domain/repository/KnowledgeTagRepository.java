package com.example.backend.knowledge.tag.domain.repository;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 知识标签仓储接口。 */
public interface KnowledgeTagRepository {
    /** 按主键查询标签及关联条目数。 */
    Optional<KnowledgeTag> findById(long id);

    /** 按名称精确查询标签及关联条目数。 */
    Optional<KnowledgeTag> findByName(String name);

    /** 创建标签并返回创建结果。 */
    KnowledgeTag create(String name, String color);

    /** 更新标签名称与展示色。 */
    void update(long id, String name, String color);

    /** 删除标签；关联表记录由外键级联清理。 */
    void deleteById(long id);

    /** 将源标签关联的全部条目迁移到目标标签（已关联的自动去重），随后删除源标签。 */
    void mergeInto(long sourceId, long targetId);

    /** 查询全部标签及关联条目数，按热度降序、主键升序。 */
    List<KnowledgeTag> findAllWithCount();

    /** 批量查询多个条目的标签名列表，避免 N+1 查询。 */
    Map<Long, List<String>> findTagNamesByEntryIds(List<Long> entryIds);

    /** 查询单个条目的标签名列表。 */
    List<String> findTagNamesByEntryId(long entryId);

    /** 替换指定条目的标签集合，缺失的标签会自动创建。 */
    void replaceEntryTags(long entryId, List<String> tagNames);
}

package com.example.backend.knowledge.tag.infrastructure.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 知识标签 MyBatis Mapper。 */
@Mapper
public interface KnowledgeTagMapper {
    @Select("SELECT t.id AS id, t.name AS name, t.color AS color, COUNT(et.entry_id) AS entryCount, t.created_at AS createdAt "
            + "FROM knowledge_tag t "
            + "LEFT JOIN knowledge_entry_tag et ON et.tag_id = t.id "
            + "GROUP BY t.id, t.name, t.color, t.created_at "
            + "ORDER BY entryCount DESC, t.id ASC")
    List<KnowledgeTagRow> findAllWithCount();

    @Select("<script>SELECT et.entry_id AS entryId, t.name AS tagName "
            + "FROM knowledge_entry_tag et "
            + "JOIN knowledge_tag t ON t.id = et.tag_id "
            + "WHERE et.entry_id IN "
            + "<foreach collection='entryIds' item='id' open='(' separator=',' close=')'>#{id}</foreach> "
            + "ORDER BY et.entry_id ASC, t.id ASC</script>")
    List<EntryTagNameRow> findTagNamesByEntryIds(@Param("entryIds") List<Long> entryIds);

    @Select("SELECT t.name FROM knowledge_entry_tag et "
            + "JOIN knowledge_tag t ON t.id = et.tag_id "
            + "WHERE et.entry_id = #{entryId} ORDER BY t.id ASC")
    List<String> findTagNamesByEntryId(@Param("entryId") long entryId);

    @Insert("INSERT IGNORE INTO knowledge_tag (name) VALUES (#{name})")
    int insertIgnoreTag(@Param("name") String name);

    @Select("SELECT id FROM knowledge_tag WHERE name = #{name}")
    Long findIdByName(@Param("name") String name);

    @Delete("DELETE FROM knowledge_entry_tag WHERE entry_id = #{entryId}")
    int deleteEntryTags(@Param("entryId") long entryId);

    @Insert("INSERT IGNORE INTO knowledge_entry_tag (entry_id, tag_id) VALUES (#{entryId}, #{tagId})")
    int insertEntryTag(@Param("entryId") long entryId, @Param("tagId") long tagId);
}

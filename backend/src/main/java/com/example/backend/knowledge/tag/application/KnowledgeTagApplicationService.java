package com.example.backend.knowledge.tag.application;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import com.example.backend.knowledge.tag.domain.repository.KnowledgeTagRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 知识标签应用服务：负责标签的增删改查、合并，以及标签名称规范化。 */
@Service
public class KnowledgeTagApplicationService {
    public static final int MAX_TAG_LENGTH = 64;
    public static final int MAX_TAGS_PER_ENTRY = 20;
    /** 标签展示色最大长度，与数据库字段保持一致。 */
    public static final int MAX_COLOR_LENGTH = 32;

    private final KnowledgeTagRepository repository;

    public KnowledgeTagApplicationService(KnowledgeTagRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<KnowledgeTag> listAll() {
        return repository.findAllWithCount();
    }

    /** 按主键查询单个标签，不存在时抛出 NoSuchElementException。 */
    @Transactional(readOnly = true)
    public KnowledgeTag get(long id) {
        return repository.findById(id).orElseThrow(() -> new NoSuchElementException("标签不存在: " + id));
    }

    /** 创建标签；名称全局唯一，已存在时拒绝创建。 */
    @Transactional
    public KnowledgeTag create(String name, String color) {
        String normalizedName = normalizeSingleName(name);
        if (repository.findByName(normalizedName).isPresent()) {
            throw new IllegalArgumentException("标签已存在: " + normalizedName);
        }
        return repository.create(normalizedName, normalizeColor(color));
    }

    /**
     * 修改标签名称或展示色。
     *
     * @param name  新名称；为 null 时保留原名称
     * @param color 新展示色；为 null 时保留原值，空字符串表示清除
     */
    @Transactional
    public KnowledgeTag update(long id, String name, String color) {
        if (name == null && color == null) {
            throw new IllegalArgumentException("请至少提供标签名称或展示色之一");
        }
        KnowledgeTag current = get(id);
        String newName = name == null ? current.name() : normalizeSingleName(name);
        String newColor = color == null ? current.color() : normalizeColor(color);
        // 新名称被其他标签占用时拒绝，提示改用合并
        repository.findByName(newName)
                .filter(other -> !other.id().equals(id))
                .ifPresent(other -> {
                    throw new IllegalArgumentException("标签名称已被占用: " + newName + "，如需合并请使用 merge_knowledge_tags");
                });
        repository.update(id, newName, newColor);
        return get(id);
    }

    /** 删除标签；仍被条目使用时拒绝，避免条目意外失去标签。 */
    @Transactional
    public boolean delete(long id) {
        KnowledgeTag tag = get(id);
        if (tag.entryCount() > 0) {
            throw new IllegalArgumentException("标签仍关联 " + tag.entryCount()
                    + " 个条目，不能删除；请先使用 merge_knowledge_tags 合并到其他标签，或调整相关条目的标签");
        }
        repository.deleteById(id);
        return true;
    }

    /** 将源标签合并到目标标签：迁移全部条目关联后删除源标签，返回合并后的目标标签。 */
    @Transactional
    public KnowledgeTag merge(long sourceId, long targetId) {
        if (sourceId == targetId) {
            throw new IllegalArgumentException("源标签与目标标签不能相同");
        }
        get(sourceId);
        get(targetId);
        repository.mergeInto(sourceId, targetId);
        return get(targetId);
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

    /** 规范化单个标签名：去除首尾空白，不能为空且不超过长度上限。 */
    private static String normalizeSingleName(String name) {
        List<String> names = normalizeTagNames(name == null ? List.of() : List.of(name));
        if (names.isEmpty()) {
            throw new IllegalArgumentException("标签名称不能为空");
        }
        return names.get(0);
    }

    /** 规范化展示色：空白视为未设置（返回 null），并限制长度。 */
    private static String normalizeColor(String color) {
        if (color == null || color.isBlank()) {
            return null;
        }
        String trimmed = color.trim();
        if (trimmed.length() > MAX_COLOR_LENGTH) {
            throw new IllegalArgumentException("标签展示色不能超过 " + MAX_COLOR_LENGTH + " 个字符");
        }
        return trimmed;
    }
}
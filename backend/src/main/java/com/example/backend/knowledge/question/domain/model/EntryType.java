package com.example.backend.knowledge.question.domain.model;

import java.util.Locale;

/** 知识条目类型：支持通用笔记、自测问答、实践指南/踩坑与速查清单。 */
public enum EntryType {
    NOTE("note"),
    QA("qa"),
    GUIDE("guide"),
    CHEATSHEET("cheatsheet");

    private final String value;

    EntryType(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    /** 规范化条目类型；为空时默认返回 note。 */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return NOTE.value;
        }
        String lowered = raw.trim().toLowerCase(Locale.ROOT);
        for (EntryType item : values()) {
            if (item.value.equals(lowered)) {
                return item.value;
            }
        }
        throw new IllegalArgumentException("不支持的条目类型: " + raw + "，仅支持 note、qa、guide、cheatsheet");
    }

    /** 规范化可选筛选参数；为空时返回 null。 */
    public static String normalizeNullable(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return normalize(raw);
    }
}

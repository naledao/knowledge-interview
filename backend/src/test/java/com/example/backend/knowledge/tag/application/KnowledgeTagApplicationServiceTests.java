package com.example.backend.knowledge.tag.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.knowledge.tag.domain.model.KnowledgeTag;
import com.example.backend.knowledge.tag.domain.repository.KnowledgeTagRepository;
import java.time.LocalDateTime;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 知识标签应用服务单元测试。 */
class KnowledgeTagApplicationServiceTests {
    private final KnowledgeTagRepository repository = mock(KnowledgeTagRepository.class);
    private final KnowledgeTagApplicationService service = new KnowledgeTagApplicationService(repository);

    private static KnowledgeTag tag(long id, String name, String color, long entryCount) {
        return new KnowledgeTag(id, name, color, entryCount, LocalDateTime.of(2026, 12, 2, 0, 0));
    }

    @Test
    void getThrowsWhenTagMissing() {
        when(repository.findById(9L)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> service.get(9L));
    }

    @Test
    void createTrimsNameAndRejectsDuplicates() {
        KnowledgeTag created = tag(1, "java", null, 0);
        when(repository.findByName("java")).thenReturn(Optional.empty());
        when(repository.create("java", null)).thenReturn(created);

        assertSame(created, service.create("  java  ", "  "));

        when(repository.findByName("java")).thenReturn(Optional.of(created));
        assertThrows(IllegalArgumentException.class, () -> service.create("java", null));
    }

    @Test
    void createRejectsBlankName() {
        assertThrows(IllegalArgumentException.class, () -> service.create("   ", null));
        verify(repository, never()).create(any(), any());
    }

    @Test
    void updateRenamesTagAndKeepsColor() {
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "a", "red", 1)), Optional.of(tag(1, "b", "red", 1)));
        when(repository.findByName("b")).thenReturn(Optional.empty());

        KnowledgeTag result = service.update(1L, "b", null);

        verify(repository).update(1L, "b", "red");
        assertEquals("b", result.name());
    }

    @Test
    void updateClearsColorWithEmptyString() {
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "a", "red", 1)));
        when(repository.findByName("a")).thenReturn(Optional.of(tag(1, "a", "red", 1)));

        service.update(1L, null, "");

        verify(repository).update(1L, "a", null);
    }

    @Test
    void updateRejectsNameUsedByAnotherTag() {
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "a", null, 1)));
        when(repository.findByName("b")).thenReturn(Optional.of(tag(2, "b", null, 3)));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> service.update(1L, "b", null));

        assertTrue(ex.getMessage().contains("merge_knowledge_tags"));
        verify(repository, never()).update(any(Long.class), any(), any());
    }

    @Test
    void updateRequiresAtLeastOneField() {
        assertThrows(IllegalArgumentException.class, () -> service.update(1L, null, null));
    }

    @Test
    void deleteRejectsTagStillInUse() {
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "a", null, 3)));

        assertThrows(IllegalArgumentException.class, () -> service.delete(1L));
        verify(repository, never()).deleteById(1L);
    }

    @Test
    void deleteRemovesUnusedTag() {
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "a", null, 0)));

        assertTrue(service.delete(1L));
        verify(repository).deleteById(1L);
    }

    @Test
    void mergeMovesEntriesAndReturnsTarget() {
        KnowledgeTag target = tag(2, "high", null, 5);
        when(repository.findById(1L)).thenReturn(Optional.of(tag(1, "high-freq", null, 2)));
        when(repository.findById(2L)).thenReturn(Optional.of(target));

        assertSame(target, service.merge(1L, 2L));
        verify(repository).mergeInto(1L, 2L);
    }

    @Test
    void mergeRejectsSameTag() {
        assertThrows(IllegalArgumentException.class, () -> service.merge(1L, 1L));
        verify(repository, never()).mergeInto(any(Long.class), any(Long.class));
    }
}
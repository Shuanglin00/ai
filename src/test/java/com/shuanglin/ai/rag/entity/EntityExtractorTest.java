package com.shuanglin.ai.rag.entity;

import com.shuanglin.ai.rag.model.ExtractedEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EntityExtractor 单元测试
 */
class EntityExtractorTest {

    @Test
    void testEntityExtractorExists() {
        assertNotNull(EntityExtractor.class);
    }

    @Test
    void testCoarseExtractMethodSignature() {
        try {
            EntityExtractor.class.getMethod("coarseExtract", String.class);
        } catch (NoSuchMethodException e) {
            fail("coarseExtract method should exist");
        }
    }

    @Test
    void testRefineEntityMethodSignature() {
        try {
            EntityExtractor.class.getMethod("refineEntity", ExtractedEntity.class, String.class);
        } catch (NoSuchMethodException e) {
            fail("refineEntity method should exist");
        }
    }

    @Test
    void testExtractedEntityBuilder() {
        ExtractedEntity entity = ExtractedEntity.builder()
                .name("测试实体")
                .type("CHARACTER")
                .description("测试描述")
                .aliases(List.of("别名1", "别名2"))
                .firstMention("第一章")
                .mentionCount(5)
                .build();

        assertEquals("测试实体", entity.getName());
        assertEquals("CHARACTER", entity.getType());
        assertEquals("测试描述", entity.getDescription());
        assertEquals(2, entity.getAliases().size());
        assertEquals("第一章", entity.getFirstMention());
        assertEquals(5, entity.getMentionCount());
    }
}

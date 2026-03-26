package com.shuanglin.ai.rag.embedding;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class EmbeddingGenerator {

    @Autowired
    @Qualifier("langchain4jEmbeddingModel")
    private EmbeddingModel embeddingModel;

    /**
     * 生成单个文本的向量
     */
    public float[] generate(String text) {
        try {
            TextSegment segment = TextSegment.from(text);
            Embedding embedding = embeddingModel.embed(segment).content();
            return embedding.vector();
        } catch (Exception e) {
            log.error("Failed to generate embedding: {}", e.getMessage(), e);
            throw new RuntimeException("Embedding generation failed", e);
        }
    }

    /**
     * 批量生成向量
     */
    public List<float[]> generateBatch(List<String> texts) {
        return texts.stream()
                .map(this::generate)
                .toList();
    }
}

package com.ithuangma.java.ai.langchain4j.Config;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.pinecone.PineconeEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmbeddingStoreConfig {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingStoreConfig.class);
    private static final int MAX_RETRIES = 3;
    private static final int BASE_DELAY_MS = 2000;

    @Bean
    public EmbeddingStore<TextSegment> embeddingStore(
            EmbeddingModel embeddingModel,
            @Value("${pinecone.enabled:true}") boolean pineconeEnabled,
            @Value("${pinecone.api.key:}") String pineconeApiKey) {

        if (!pineconeEnabled) {
            log.info("Pinecone is disabled, using InMemoryEmbeddingStore");
            return new InMemoryEmbeddingStore<>();
        }
        if (pineconeApiKey == null || pineconeApiKey.isBlank()) {
            log.warn("Pinecone API key not configured, falling back to InMemoryEmbeddingStore");
            return new InMemoryEmbeddingStore<>();
        }

        Embedding testEmbedding;
        try {
            log.info("Testing configured embedding model before connecting to Pinecone...");
            testEmbedding = embeddingModel.embed("test").content();
        } catch (Exception exception) {
            log.warn("Embedding model test failed; Pinecone connection was not tested: {}", exception.getMessage());
            log.warn("Falling back to InMemoryEmbeddingStore; embedding-dependent operations still require a working embedding model");
            return new InMemoryEmbeddingStore<>();
        }

        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                log.info("Connecting to Pinecone (attempt {}/{})", attempt, MAX_RETRIES);
                PineconeEmbeddingStore store = PineconeEmbeddingStore.builder()
                        .apiKey(pineconeApiKey)
                        .index("friendmatch-index")
                        .nameSpace("friendmatch-namespace")
                        .build();
                
                log.info("Testing Pinecone connection...");
                var testRequest = dev.langchain4j.store.embedding.EmbeddingSearchRequest.builder()
                        .queryEmbedding(testEmbedding)
                        .maxResults(1)
                        .build();
                store.search(testRequest);
                
                log.info("✓ Successfully connected to Pinecone");
                return store;
            } catch (Exception e) {
                log.warn("Pinecone connection attempt {} failed: {}", attempt, e.getMessage());
                if (attempt < MAX_RETRIES) {
                    long delay = (long) BASE_DELAY_MS * attempt;
                    log.info("Retrying in {}ms...", delay);
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        log.warn("All Pinecone connection attempts failed, falling back to InMemoryEmbeddingStore");
        return new InMemoryEmbeddingStore<>();
    }
}

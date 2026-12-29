package com.ithuangma.java.ai.langchain4j.Config;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(OutputCaptureExtension.class)
class EmbeddingStoreConfigTest {

    private final EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(EmbeddingStoreConfig.class)
            .withBean(EmbeddingModel.class, () -> embeddingModel);

    @Test
    void skipsRemoteCallsWhenPineconeIsDisabled() {
        contextRunner.withPropertyValues("pinecone.enabled=false", "pinecone.api.key=test-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(EmbeddingStore.class)).isInstanceOf(InMemoryEmbeddingStore.class);
                    verifyNoInteractions(embeddingModel);
                });
    }

    @Test
    void skipsRemoteCallsWhenConfiguredKeyIsBlank() {
        contextRunner.withPropertyValues("pinecone.enabled=true", "pinecone.api.key=")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(EmbeddingStore.class)).isInstanceOf(InMemoryEmbeddingStore.class);
                    verifyNoInteractions(embeddingModel);
                });
    }

    @Test
    void reportsEmbeddingFailureWithoutRetryingPinecone(CapturedOutput output) {
        when(embeddingModel.embed("test")).thenThrow(new IllegalStateException("AllocationQuota.FreeTierOnly"));

        contextRunner.withPropertyValues("pinecone.enabled=true", "pinecone.api.key=test-key")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(EmbeddingStore.class)).isInstanceOf(InMemoryEmbeddingStore.class);
                    verify(embeddingModel).embed("test");
                    verifyNoMoreInteractions(embeddingModel);
                    assertThat(output).contains("Embedding model test failed", "AllocationQuota.FreeTierOnly")
                            .doesNotContain("Connecting to Pinecone", "All Pinecone connection attempts failed");
                });
    }
}

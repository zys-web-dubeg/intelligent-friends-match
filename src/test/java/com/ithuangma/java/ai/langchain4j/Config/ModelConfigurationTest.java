package com.ithuangma.java.ai.langchain4j.Config;

import dev.langchain4j.community.dashscope.spring.AutoConfig;
import dev.langchain4j.community.model.dashscope.QwenChatModel;
import dev.langchain4j.community.model.dashscope.QwenEmbeddingModel;
import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class ModelConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AutoConfig.class))
            .withUserConfiguration(ModelConfigScan.class)
            .withPropertyValues(
                    "langchain4j.community.dashscope.chat-model.api-key=configured-chat-key",
                    "langchain4j.community.dashscope.chat-model.model-name=configured-chat-model",
                    "langchain4j.community.dashscope.streaming-chat-model.api-key=configured-streaming-key",
                    "langchain4j.community.dashscope.streaming-chat-model.model-name=configured-streaming-model",
                    "langchain4j.community.dashscope.embedding-model.api-key=configured-embedding-key",
                    "langchain4j.community.dashscope.embedding-model.model-name=configured-embedding-model",
                    "pinecone.enabled=false");

    @Test
    void usesOneEmbeddingModelWithConfiguredNameAndApiKey() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(EmbeddingModel.class);
            QwenEmbeddingModel model = context.getBean(QwenEmbeddingModel.class);
            assertThat(ReflectionTestUtils.getField(model, "modelName")).isEqualTo("configured-embedding-model");
            assertThat(ReflectionTestUtils.getField(model, "apiKey")).isEqualTo("configured-embedding-key");
        });
    }

    @Test
    void usesConfiguredChatAndStreamingModelsWithExistingBeanNames() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed()
                    .hasSingleBean(QwenChatModel.class)
                    .hasSingleBean(QwenStreamingChatModel.class);
            QwenChatModel chatModel = context.getBean("qwenChatModel", QwenChatModel.class);
            QwenStreamingChatModel streamingModel = context.getBean("qwenStreamingChatModel", QwenStreamingChatModel.class);
            assertThat(chatModel.defaultRequestParameters().modelName()).isEqualTo("configured-chat-model");
            assertThat(streamingModel.defaultRequestParameters().modelName()).isEqualTo("configured-streaming-model");
            assertThat(ReflectionTestUtils.getField(chatModel, "apiKey")).isEqualTo("configured-chat-key");
            assertThat(ReflectionTestUtils.getField(streamingModel, "apiKey")).isEqualTo("configured-streaming-key");
        });
    }

    @Test
    void usesInMemoryStoreWhenPineconeIsDisabled() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(EmbeddingStore.class);
            assertThat(context.getBean(EmbeddingStore.class)).isInstanceOf(InMemoryEmbeddingStore.class);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = EmbeddingStoreConfig.class, useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
                    pattern = ".*(DashScopeConfig|EmbeddingStoreConfig)"))
    static class ModelConfigScan {
    }
}

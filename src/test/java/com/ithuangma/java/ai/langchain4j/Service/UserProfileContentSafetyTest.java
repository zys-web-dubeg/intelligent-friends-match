package com.ithuangma.java.ai.langchain4j.Service;

import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.Service.Impl.UserProfileServiceImpl;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.UserProfileMapper;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserProfileContentSafetyTest {
    private UserProfileServiceImpl profiles;
    private UserProfileMapper mapper;
    private EmbeddingModel embeddingModel;
    private EmbeddingStore<TextSegment> embeddingStore;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ContentSafetyProperties properties = new ContentSafetyProperties();
        properties.setSensitiveWords(List.of("笨蛋"));
        properties.setHighRiskWords(List.of("高风险词"));
        profiles = new UserProfileServiceImpl();
        mapper = mock(UserProfileMapper.class);
        embeddingModel = mock(EmbeddingModel.class);
        embeddingStore = mock(EmbeddingStore.class);
        ReflectionTestUtils.setField(profiles, "userProfileMapper", mapper);
        ReflectionTestUtils.setField(profiles, "embeddingModel", embeddingModel);
        ReflectionTestUtils.setField(profiles, "embeddingStore", embeddingStore);
        ReflectionTestUtils.setField(profiles, "contentSafetyService", new ContentSafetyService(properties));
        when(embeddingModel.embed(any(TextSegment.class)))
                .thenReturn(Response.from(Embedding.from(new float[]{0.1f, 0.2f})));
    }

    @Test
    void filtersAllSixProfileFieldsAndIntroductionBeforePersistenceAndEmbedding() {
        UserProfile profile = UserProfile.builder().userId(8L).mbtiType("笨蛋").tags("[\"笨蛋\"]")
                .interests("笨蛋").preferences("笨蛋").personalityTraits("笨蛋")
                .communicationStyle("笨蛋").introduction("你好，笨蛋。")
                .avatar("https://example.test/高风险词/笨蛋.png").build();

        profiles.saveUserProfile(profile);

        ArgumentCaptor<UserProfile> saved = ArgumentCaptor.forClass(UserProfile.class);
        verify(mapper).insert(saved.capture());
        assertEquals("**", saved.getValue().getMbtiType());
        assertEquals("[\"**\"]", saved.getValue().getTags());
        assertEquals("**", saved.getValue().getInterests());
        assertEquals("**", saved.getValue().getPreferences());
        assertEquals("**", saved.getValue().getPersonalityTraits());
        assertEquals("**", saved.getValue().getCommunicationStyle());
        assertEquals("你好，**。", saved.getValue().getIntroduction());
        assertEquals("https://example.test/高风险词/笨蛋.png", saved.getValue().getAvatar());
        ArgumentCaptor<TextSegment> embedded = ArgumentCaptor.forClass(TextSegment.class);
        verify(embeddingModel).embed(embedded.capture());
        assertFalse(embedded.getValue().text().contains("笨蛋"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mbtiType", "tags", "interests", "preferences",
            "personalityTraits", "communicationStyle", "introduction"})
    void rejectsHighRiskInEveryTextFieldBeforeAnyDatabaseOrEmbeddingCall(String field) {
        UserProfile profile = UserProfile.builder().userId(8L).build();
        ReflectionTestUtils.setField(profile, field, "高\u200B风险词");

        assertThrows(BusinessException.class, () -> profiles.saveUserProfile(profile));

        verifyNoInteractions(mapper, embeddingModel, embeddingStore);
    }

    @Test
    void updateTagsUsesTheSameFilterForExistingProfiles() {
        when(mapper.selectOne(any())).thenReturn(UserProfile.builder().id(80L).userId(8L)
                .introduction("笨蛋").build());

        UserProfile saved = profiles.updateUserTags(8L, "[\"笨蛋\"]");

        assertEquals("[\"**\"]", saved.getTags());
        assertEquals("**", saved.getIntroduction());
        verify(mapper).updateById(saved);
    }

    @Test
    void updateTagsCannotBypassRejectionForNewProfiles() {
        assertThrows(BusinessException.class, () -> profiles.updateUserTags(8L, "高风险词"));

        verify(mapper, never()).insert(any(UserProfile.class));
        verify(mapper, never()).updateById(any(UserProfile.class));
        verifyNoInteractions(embeddingModel, embeddingStore);
    }
}

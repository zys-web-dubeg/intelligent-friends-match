package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.ithuangma.java.ai.langchain4j.Service.Impl.UserProfileServiceImpl;
import com.ithuangma.java.ai.langchain4j.common.ErrorCode;
import com.ithuangma.java.ai.langchain4j.entity.UserProfile;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import com.ithuangma.java.ai.langchain4j.mapper.UserProfileMapper;
import com.ithuangma.java.ai.langchain4j.matching.MatchResult;
import com.ithuangma.java.ai.langchain4j.matching.MultiDimensionMatcher;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserProfileRecommendationSafetyTest {
    private static final String CACHE_KEY = "user:similarity:users:user:8:limit:3";
    private UserProfileServiceImpl profiles;
    private UserProfileMapper mapper;
    private UserSafetyService safety;
    private EmbeddingModel embeddingModel;
    private EmbeddingStore<TextSegment> embeddingStore;
    private MultiDimensionMatcher matcher;
    private ValueOperations<String, Object> cache;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        profiles = new UserProfileServiceImpl();
        mapper = mock(UserProfileMapper.class);
        safety = mock(UserSafetyService.class);
        embeddingModel = mock(EmbeddingModel.class);
        embeddingStore = mock(EmbeddingStore.class);
        matcher = mock(MultiDimensionMatcher.class);
        RedisTemplate<String, Object> redis = mock(RedisTemplate.class);
        cache = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(cache);
        ReflectionTestUtils.setField(profiles, "userProfileMapper", mapper);
        ReflectionTestUtils.setField(profiles, "userSafetyService", safety);
        ReflectionTestUtils.setField(profiles, "embeddingModel", embeddingModel);
        ReflectionTestUtils.setField(profiles, "embeddingStore", embeddingStore);
        ReflectionTestUtils.setField(profiles, "multiDimensionMatcher", matcher);
        ReflectionTestUtils.setField(profiles, "redisTemplate", redis);
    }

    @Test
    void cachedRecommendationsRecheckEligibilityAndPreserveOriginalRanking() {
        UserProfile first = profile(9L);
        UserProfile denied = profile(10L);
        UserProfile last = profile(11L);
        when(cache.get(CACHE_KEY)).thenReturn(List.of(first, denied, last));
        when(safety.eligibleRecommendationIds(8L, List.of(9L, 10L, 11L)))
                .thenReturn(List.of(11L, 9L));

        try (MockedStatic<CompletableFuture> asynchronous = mockStatic(CompletableFuture.class)) {
            assertEquals(List.of(first, last), profiles.findSimilarUsers(8L, 3));
            asynchronous.verify(() -> CompletableFuture.runAsync(any(Runnable.class)));
        }

        verify(safety).eligibleRecommendationIds(8L, List.of(9L, 10L, 11L));
        verifyNoInteractions(mapper, embeddingModel, embeddingStore, matcher);
    }

    @Test
    void cachedRecommendationsDoNotFallBackToUnfilteredResultsWhenSafetyRejects() {
        when(cache.get(CACHE_KEY)).thenReturn(List.of(profile(9L)));
        when(safety.eligibleRecommendationIds(8L, List.of(9L)))
                .thenThrow(new BusinessException("账号暂时不可用", ErrorCode.FORBIDDEN.getCode(), ""));

        try (MockedStatic<CompletableFuture> asynchronous = mockStatic(CompletableFuture.class)) {
            BusinessException failure = assertThrows(BusinessException.class, () -> profiles.findSimilarUsers(8L, 3));
            assertEquals("账号暂时不可用", failure.getMessage());
            asynchronous.verifyNoInteractions();
        }

        verifyNoInteractions(mapper, embeddingModel, embeddingStore, matcher);
    }

    @Test
    @SuppressWarnings("unchecked")
    void freshRecommendationsFilterCandidatesBeforeProfileLoadingAndScoring() {
        UserProfile self = profile(8L);
        UserProfile first = profile(9L);
        UserProfile last = profile(11L);
        when(mapper.selectOne(any())).thenReturn(self);
        when(embeddingModel.embed(anyString()))
                .thenReturn(Response.from(Embedding.from(new float[]{0.1f, 0.2f})));
        EmbeddingSearchResult<TextSegment> search = mock(EmbeddingSearchResult.class);
        when(search.matches()).thenReturn(List.of(match(9L), match(10L), match(11L)));
        when(embeddingStore.search(any(EmbeddingSearchRequest.class))).thenReturn(search);
        when(safety.eligibleRecommendationIds(8L, List.of(9L, 10L, 11L)))
                .thenReturn(List.of(9L, 11L));
        when(safety.eligibleRecommendationIds(8L, List.of(11L, 9L))).thenReturn(List.of(11L, 9L));
        when(mapper.selectList(any())).thenReturn(List.of(first, last));
        when(matcher.scoreUserSimilarity(self, first)).thenReturn(new MatchResult(0.4, List.of()));
        when(matcher.scoreUserSimilarity(self, last)).thenReturn(new MatchResult(0.9, List.of()));

        assertEquals(List.of(last, first), profiles.findSimilarUsers(8L, 3));

        ArgumentCaptor<QueryWrapper<UserProfile>> query = ArgumentCaptor.forClass(QueryWrapper.class);
        InOrder order = inOrder(safety, mapper, matcher);
        order.verify(safety).eligibleRecommendationIds(8L, List.of(9L, 10L, 11L));
        order.verify(mapper).selectList(query.capture());
        order.verify(matcher).scoreUserSimilarity(self, first);
        order.verify(matcher).scoreUserSimilarity(self, last);
        query.getValue().getSqlSegment();
        assertEquals(Set.of(9L, 11L), new HashSet<>(query.getValue().getParamNameValuePairs().values()));
        verify(cache).set(CACHE_KEY, List.of(last, first), Duration.ofMinutes(30));
    }

    @Test
    void historicalProfileReadsRemainAvailableWithoutRecommendationChecks() {
        UserProfile history = profile(9L);
        when(mapper.selectOne(any())).thenReturn(history);

        assertSame(history, profiles.getUserProfileByUserId(9L));

        verifyNoInteractions(safety, embeddingModel, embeddingStore, matcher);
    }

    private UserProfile profile(Long userId) {
        return UserProfile.builder().userId(userId).interests("阅读").build();
    }

    @SuppressWarnings("unchecked")
    private EmbeddingMatch<TextSegment> match(Long userId) {
        Metadata metadata = new Metadata();
        metadata.put("user_id", userId.toString());
        EmbeddingMatch<TextSegment> match = mock(EmbeddingMatch.class);
        when(match.embedded()).thenReturn(TextSegment.from("候选画像", metadata));
        return match;
    }
}

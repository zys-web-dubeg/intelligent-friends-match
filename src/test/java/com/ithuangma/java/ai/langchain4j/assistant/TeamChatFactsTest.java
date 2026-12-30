package com.ithuangma.java.ai.langchain4j.assistant;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamChatFactsTest {
    @ParameterizedTest
    @ValueSource(strings = {"AI 助手，我们群里有多少人？", "@AI助手 当前队伍成员名单", "请问我们队伍有几位成员呢？",
            "我们团队有哪些成员", "那都有谁？", "群里有谁", "我们群一共几个人", "成员名字", "当前群的所有成员的名单"})
    void recognizesSimpleQuestionsAboutTheCurrentRoster(String question) {
        assertTrue(TeamChatFacts.isRosterQuestion(question), question);
    }

    @ParameterizedTest
    @ValueSource(strings = {"请写一条查询我们群里有多少人的SQL", "设计一个成员列表页面", "成员名单应该怎么展示？",
            "请按成员技能分工", "你知道谁擅长Java吗", "其他队伍有多少人", "我们群里有几个人擅长设计？", "你好"})
    void leavesDiscussionAndImplementationRequestsToTheGroundedModel(String question) {
        assertFalse(TeamChatFacts.isRosterQuestion(question), question);
    }
}

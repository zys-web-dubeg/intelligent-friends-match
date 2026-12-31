package com.ithuangma.java.ai.langchain4j.assistant;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.ithuangma.java.ai.langchain4j.Config.ContentSafetyProperties;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.Impl.TeamServiceImpl;
import com.ithuangma.java.ai.langchain4j.Service.Impl.UserServiceImpl;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.entity.TeamMemberRelation;
import com.ithuangma.java.ai.langchain4j.entity.TeamProfile;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.TeamMemberRelationMapper;
import com.ithuangma.java.ai.langchain4j.mapper.TeamProfileMapper;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named = "phase2.integration", matches = "true")
class TeamChatFactsIntegrationTest {
    @Test
    void answersFromCurrentMysqlMembershipAndUserRecordsAfterJoinsRenamesAndLeaves() throws Exception {
        Properties properties = new Properties();
        try (var resource = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(resource);
        }
        DriverManagerDataSource dataSource = new DriverManagerDataSource(properties.getProperty("spring.datasource.url"),
                properties.getProperty("spring.datasource.username"), properties.getProperty("spring.datasource.password"));
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(UserMapper.class);
        configuration.addMapper(TeamProfileMapper.class);
        configuration.addMapper(TeamMemberRelationMapper.class);
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setConfiguration(configuration);
        try (var session = factoryBean.getObject().openSession(false)) {
            try {
                UserMapper users = session.getMapper(UserMapper.class);
                TeamProfileMapper teams = session.getMapper(TeamProfileMapper.class);
                TeamMemberRelationMapper relations = session.getMapper(TeamMemberRelationMapper.class);
                String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
                User first = new User();
                first.setUsername("team_facts_first_" + suffix);
                first.setPassword("team-facts-placeholder");
                users.insert(first);
                User second = new User();
                second.setUsername("team_facts_second_" + suffix);
                second.setPassword("team-facts-placeholder");
                users.insert(second);
                TeamProfile team = TeamProfile.builder().name("team_facts_qa_" + suffix).accessLevel(0).build();
                teams.insert(team);
                relations.insert(TeamMemberRelation.builder().teamId(team.getId()).userId(first.getId()).role("admin").build());

                TeamServiceImpl teamService = new TeamServiceImpl();
                ReflectionTestUtils.setField(teamService, "teamProfileMapper", teams);
                ReflectionTestUtils.setField(teamService, "teamMemberRelationMapper", relations);
                UserServiceImpl userService = new UserServiceImpl(new UserPresenceService(users));
                ReflectionTestUtils.setField(userService, "baseMapper", users);
                ChatLanguageModel model = mock(ChatLanguageModel.class);
                TeamChatAssistant assistant = new TeamChatAssistant();
                ReflectionTestUtils.setField(assistant, "contentSafetyService",
                        new ContentSafetyService(new ContentSafetyProperties()));
                ReflectionTestUtils.setField(assistant, "teamService", teamService);
                ReflectionTestUtils.setField(assistant, "userService", userService);
                ReflectionTestUtils.setField(assistant, "mongoTemplate", mock(MongoTemplate.class));
                ReflectionTestUtils.setField(assistant, "chatModel", model);
                String teamId = team.getId().toString();
                String userId = first.getId().toString();

                String initial = assistant.generateTeamReply(teamId, userId, "我们群里有几个人");
                assertTrue(initial.contains("1 位真人成员"), initial);
                assertTrue(initial.contains(first.getUsername()), initial);
                assertFalse(initial.contains(second.getUsername()), initial);

                relations.insert(TeamMemberRelation.builder().teamId(team.getId()).userId(second.getId()).role("member").build());
                String joined = assistant.generateTeamReply(teamId, userId, "那都有谁");
                assertTrue(joined.contains("2 位真人成员"), joined);
                assertTrue(joined.contains("共 3 位"), joined);
                assertTrue(joined.contains(second.getUsername()), joined);

                String oldName = second.getUsername();
                second.setUsername("team_facts_renamed_" + suffix);
                users.updateById(second);
                String renamed = assistant.generateTeamReply(teamId, userId, "成员名单");
                assertTrue(renamed.contains(second.getUsername()), renamed);
                assertFalse(renamed.contains(oldName), renamed);

                relations.delete(new QueryWrapper<TeamMemberRelation>().eq("team_id", team.getId()).eq("user_id", second.getId()));
                String left = assistant.generateTeamReply(teamId, userId, "我们群里有几个人");
                assertTrue(left.contains("1 位真人成员"), left);
                assertFalse(left.contains(second.getUsername()), left);
                verifyNoInteractions(model);
            } finally {
                session.rollback(true);
            }
        }
    }
}

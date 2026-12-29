package com.ithuangma.java.ai.langchain4j.Service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.ithuangma.java.ai.langchain4j.entity.User;
import com.ithuangma.java.ai.langchain4j.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "phase2.integration", matches = "true")
class UserPresenceIntegrationTest {
    @Test
    void existingMysqlFieldsSupportEntityMappingAndConnectionLifecycle() throws Exception {
        Properties properties = new Properties();
        try (var resource = Files.newBufferedReader(Path.of("src/main/resources/application.properties"))) {
            properties.load(resource);
        }
        DriverManagerDataSource dataSource = new DriverManagerDataSource(properties.getProperty("spring.datasource.url"),
                properties.getProperty("spring.datasource.username"), properties.getProperty("spring.datasource.password"));
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(UserMapper.class);
        MybatisSqlSessionFactoryBean factoryBean = new MybatisSqlSessionFactoryBean();
        factoryBean.setDataSource(dataSource);
        factoryBean.setConfiguration(configuration);
        try (var session = factoryBean.getObject().openSession(false)) {
            try {
                UserMapper mapper = session.getMapper(UserMapper.class);
                User user = new User();
                user.setUsername("phase2_qa_" + UUID.randomUUID().toString().replace("-", ""));
                user.setPassword("phase2-qa-placeholder");
                mapper.insert(user);
                UserPresenceService presence = new UserPresenceService(mapper);
                presence.touchActive(user.getId());
                User active = mapper.selectById(user.getId());
                assertEquals("online", active.getOnlineStatus());
                assertNotNull(active.getLastActiveTime());
                presence.connected(user.getId(), "first");
                presence.connected(user.getId(), "second");
                presence.disconnected(user.getId(), "first");
                assertEquals("online", mapper.selectById(user.getId()).getOnlineStatus());
                presence.disconnected(user.getId(), "second");
                User offline = mapper.selectById(user.getId());
                assertEquals("offline", offline.getOnlineStatus());
                assertFalse(offline.getLastActiveTime().isBefore(LocalDateTime.now().minusMinutes(1)));
            } finally {
                session.rollback(true);
            }
        }
    }
}

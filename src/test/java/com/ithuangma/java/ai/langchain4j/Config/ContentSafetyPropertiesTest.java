package com.ithuangma.java.ai.langchain4j.Config;

import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.*;

class ContentSafetyPropertiesTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
            .withUserConfiguration(ContentSafetyProperties.class);

    @Test
    void loadsTheIndependentUtf8Dictionary() {
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            ContentSafetyProperties properties = context.getBean(ContentSafetyProperties.class);
            ContentSafetyService safety = new ContentSafetyService(properties);

            assertTrue(properties.isEnabled());
            assertTrue(properties.getSensitiveWords().contains("笨蛋"));
            assertEquals("**", safety.filter("笨蛋", "test.input"));
            assertThrows(BusinessException.class, () -> safety.filter("毒品交易", "test.input"));
        });
    }

    @Test
    void supportsExternalConfigurationOverrides() {
        runner.withPropertyValues("app.content-safety.enabled=false",
                "app.content-safety.sensitive-words[0]=替换项",
                "app.content-safety.high-risk-words[0]=拒绝项").run(context -> {
            ContentSafetyProperties properties = context.getBean(ContentSafetyProperties.class);

            assertFalse(properties.isEnabled());
            assertEquals("替换项", properties.getSensitiveWords().get(0));
            assertEquals("拒绝项", properties.getHighRiskWords().get(0));
        });
    }
}

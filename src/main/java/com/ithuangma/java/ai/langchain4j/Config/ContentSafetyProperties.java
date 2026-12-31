package com.ithuangma.java.ai.langchain4j.Config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;

import java.util.ArrayList;
import java.util.List;

@Configuration
@PropertySource(value = "classpath:content-safety.properties", encoding = "UTF-8")
@ConfigurationProperties(prefix = "app.content-safety")
public class ContentSafetyProperties {
    private boolean enabled = true;
    private List<String> sensitiveWords = new ArrayList<>();
    private List<String> highRiskWords = new ArrayList<>();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getSensitiveWords() {
        return sensitiveWords;
    }

    public void setSensitiveWords(List<String> sensitiveWords) {
        this.sensitiveWords = sensitiveWords;
    }

    public List<String> getHighRiskWords() {
        return highRiskWords;
    }

    public void setHighRiskWords(List<String> highRiskWords) {
        this.highRiskWords = highRiskWords;
    }
}

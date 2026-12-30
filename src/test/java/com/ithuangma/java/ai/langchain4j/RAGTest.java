package com.ithuangma.java.ai.langchain4j;

import dev.langchain4j.community.model.dashscope.QwenTokenizer;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenizer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
public class RAGTest {
    @Value("${langchain4j.community.dashscope.chat-model.api-key}")
    private String dashScopeApiKey;

    @Value("${langchain4j.community.dashscope.chat-model.model-name}")
    private String dashScopeModelName;

    @Test
    public void testTokenCount() {
        String text = "这是一个示例文本，用于测试 token 长度的计算。";
        UserMessage userMessage = UserMessage.userMessage(text);
        //计算 token 长度
        QwenTokenizer tokenizer = new QwenTokenizer(dashScopeApiKey, dashScopeModelName);
        //HuggingFaceTokenizer tokenizer = new HuggingFaceTokenizer();
        int count = tokenizer.estimateTokenCountInMessage(userMessage);
        System.out.println("token长度：" + count);
    }
}

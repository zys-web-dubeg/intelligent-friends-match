package com.ithuangma.java.ai.langchain4j.websocket;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ithuangma.java.ai.langchain4j.Story.ChatMessage;
import com.ithuangma.java.ai.langchain4j.Story.ChatSession;
import com.ithuangma.java.ai.langchain4j.Service.UserPresenceService;
import com.ithuangma.java.ai.langchain4j.Service.AccountSecurityService;
import com.ithuangma.java.ai.langchain4j.Service.ContentSafetyService;
import com.ithuangma.java.ai.langchain4j.Service.TeamCollaborationAccess;
import com.ithuangma.java.ai.langchain4j.exception.BusinessException;
import io.jsonwebtoken.Claims;
import com.ithuangma.java.ai.langchain4j.assistant.TeamChatAssistant;
import com.ithuangma.java.ai.langchain4j.util.JwtUtils;
import com.ithuangma.java.ai.langchain4j.util.SpringContextUtil;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.websocket.*;
import jakarta.websocket.server.PathParam;
import jakarta.websocket.server.ServerEndpoint;
import java.io.IOException;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.TimeUnit;

@ServerEndpoint("/websocket/team/{teamId}/{userId}")
@Component
public class TeamChatWebSocket {
    private static final Logger log = LoggerFactory.getLogger(TeamChatWebSocket.class);
    private static final ConcurrentHashMap<String, Boolean> aiRepliesInProgress = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<AiConversationKey, Boolean> activeAiConversations = new ConcurrentHashMap<>();

    // 存储所有连接的会话
    private static CopyOnWriteArraySet<TeamChatWebSocket> webSocketSet = new CopyOnWriteArraySet<>();

    // 存储用户ID到WebSocket实例的映射
    private static ConcurrentHashMap<String, TeamChatWebSocket> connections = new ConcurrentHashMap<>();

    private Session session;
    private String teamId;
    private String userId;
    private String authenticationToken;

    private static final ObjectMapper objectMapper = new ObjectMapper();

    private MongoTemplate mongoTemplate;
    private TeamAiTriggerPolicy teamAiTriggerPolicy;
    private final UserPresenceService userPresenceService;
    private final AccountSecurityService accountSecurityService;
    private final TeamCollaborationAccess teamAccess;
    private final ContentSafetyService contentSafetyService;

    public TeamChatWebSocket() {
        this(SpringContextUtil.getBean(MongoTemplate.class), SpringContextUtil.getBean(TeamAiTriggerPolicy.class),
                SpringContextUtil.getBean(UserPresenceService.class), SpringContextUtil.getBean(AccountSecurityService.class),
                SpringContextUtil.getBean(TeamCollaborationAccess.class), SpringContextUtil.getBean(ContentSafetyService.class));
    }

    TeamChatWebSocket(MongoTemplate mongoTemplate, TeamAiTriggerPolicy teamAiTriggerPolicy,
                      UserPresenceService userPresenceService, AccountSecurityService accountSecurityService,
                      TeamCollaborationAccess teamAccess, ContentSafetyService contentSafetyService) {
        this.mongoTemplate = mongoTemplate;
        this.teamAiTriggerPolicy = teamAiTriggerPolicy;
        this.userPresenceService = userPresenceService;
        this.accountSecurityService = accountSecurityService;
        this.teamAccess = teamAccess;
        this.contentSafetyService = contentSafetyService;
    }

    @OnOpen
    public void onOpen(Session session, @PathParam("teamId") String teamId, @PathParam("userId") String userId) {
        // 验证JWT token
        String queryString = session.getQueryString();
        String token = null;
        try {
            if (queryString != null) {
                for (String param : queryString.split("&")) {
                    String[] pair = param.split("=", 2);
                    if (pair.length == 2 && "token".equals(pair[0])) {
                        token = java.net.URLDecoder.decode(pair[1], java.nio.charset.StandardCharsets.UTF_8);
                        break;
                    }
                }
            }
            Claims claims = JwtUtils.parseToken(token);
            accountSecurityService.validateClaims(claims);
            if (!userId.equals(String.valueOf(claims.get("userId", Long.class)))) {
                throw new IllegalArgumentException("User mismatch");
            }
            teamAccess.requireMember(Long.valueOf(teamId), Long.valueOf(userId));
        } catch (RuntimeException failure) {
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "未授权访问"));
            } catch (IOException ignored) {
            }
            return;
        }

        this.session = session;
        this.teamId = teamId;
        this.userId = userId;
        this.authenticationToken = token;
        webSocketSet.add(this);
        connections.put(teamId + "_" + userId, this);
        userPresenceService.connected(Long.valueOf(userId), session.getId());

        System.out.println("用户 " + userId + " 连接到队伍 " + teamId + "，当前连接数：" + webSocketSet.size());

        sendMessage("{\"type\":\"CONNECT\",\"message\":\"连接成功\",\"userId\":\"" + userId + "\",\"teamId\":\"" + teamId + "\"}");
        activeAiConversations.compute(conversationKey(), (key, active) -> {
            sendConversationState(Boolean.TRUE.equals(active));
            return active;
        });
        aiRepliesInProgress.computeIfPresent(teamId, (currentTeam, active) -> {
            sendEvent(Map.of("type", "AI_THINKING", "thinking", true));
            return active;
        });
    }

    @OnClose
    public void onClose() {
        if (!webSocketSet.remove(this)) {
            return;
        }
        if (teamId != null && userId != null) {
            connections.remove(teamId + "_" + userId, this);
            userPresenceService.disconnected(Long.valueOf(userId), session.getId());
            System.out.println("用户 " + userId + " 断开连接，当前连接数：" + webSocketSet.size());
        } else {
            // 只记录调试信息，不打印到控制台
            System.out.println("WebSocket连接关闭（未认证或临时连接），当前连接数：" + webSocketSet.size());
        }
    }

    @OnMessage
    public void onMessage(String message, Session session) {
        if (this.session != session || !webSocketSet.contains(this)) {
            return;
        }
        try {
            if (!isAuthorized()) {
                return;
            }
            ChatMessageDto chatMessage = objectMapper.readValue(message, ChatMessageDto.class);
            if ("AI_CONVERSATION_START".equals(chatMessage.getType())
                    || "AI_CONVERSATION_END".equals(chatMessage.getType())) {
                userPresenceService.touchActive(Long.valueOf(userId));
                setAiConversationActive("AI_CONVERSATION_START".equals(chatMessage.getType()));
                return;
            }
            String content = chatMessage.getContent();
            if (content == null || content.isBlank() || content.codePointCount(0, content.length()) > 2000) {
                sendMessage("{\"type\":\"ERROR\",\"message\":\"消息需为 1–2000 个字符\"}");
                return;
            }
            chatMessage.setContent(contentSafetyService.filter(content, "team-chat"));
            userPresenceService.touchActive(Long.valueOf(userId));

            handleNormalMessage(chatMessage);
        } catch (BusinessException failure) {
            sendEvent(Map.of("type", "ERROR", "message", failure.getMessage()));
        } catch (Exception failure) {
            log.warn("队伍消息处理失败，teamId={}，userId={}", teamId, userId);
            sendEvent(Map.of("type", "ERROR", "message", "消息发送失败，请稍后重试"));
        }
    }

    private boolean isAuthorized() {
        try {
            accountSecurityService.validateClaims(JwtUtils.parseToken(authenticationToken));
            teamAccess.requireMember(Long.valueOf(teamId), Long.valueOf(userId));
            return true;
        } catch (RuntimeException failure) {
            try {
                session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, "登录状态或队伍权限已失效，请重新登录"));
            } catch (IOException ignored) {
            }
            onClose();
            activeAiConversations.remove(conversationKey());
            return false;
        }
    }

    // 处理普通消息
    private void handleNormalMessage(ChatMessageDto chatMessage) throws Exception {
        // 构建完整的聊天消息
        ChatMessage dbMessage = ChatMessage.builder()
                .senderId(userId)
                .senderType("HUMAN") // 标识是人类用户发送的
                .content(chatMessage.getContent())
                .timestamp(new java.util.Date())
                .build();

        appendMessage(dbMessage);

        // 向队伍中的所有成员广播消息
        broadcastToTeam(teamId, userId, chatMessage.getContent(), dbMessage.getTimestamp());

        boolean calledAssistant = "AI_TRIGGER".equals(chatMessage.getType())
                || teamAiTriggerPolicy.shouldAIParticipate(chatMessage.getContent());
        if (calledAssistant && !activeAiConversations.containsKey(conversationKey())) {
            setAiConversationActive(true);
        }
        if (calledAssistant || activeAiConversations.containsKey(conversationKey())) {
            handleAITrigger(chatMessage.getContent());
        }
    }

    private AiConversationKey conversationKey() {
        return new AiConversationKey(teamId, userId);
    }

    private void setAiConversationActive(boolean active) {
        activeAiConversations.compute(conversationKey(), (key, previous) -> {
            for (TeamChatWebSocket socket : webSocketSet) {
                if (teamId.equals(socket.teamId) && userId.equals(socket.userId)) {
                    socket.sendConversationState(active);
                }
            }
            return active ? true : null;
        });
    }

    private void sendConversationState(boolean active) {
        sendEvent(Map.of("type", "AI_CONVERSATION", "active", active, "teamId", teamId, "userId", userId));
    }

    private void appendMessage(ChatMessage message) {
        Update update = new Update()
                .setOnInsert("sessionId", teamId)
                .setOnInsert("type", "GROUP")
                .setOnInsert("teamId", teamId)
                .push("messages", message)
                .set("lastActiveTime", message.getTimestamp());
        if ("HUMAN".equals(message.getSenderType())) {
            update.addToSet("participants", message.getSenderId());
        }
        Query sessionQuery = Query.query(Criteria.where("_id").is(teamId));
        try {
            mongoTemplate.upsert(sessionQuery, update, ChatSession.class, "chat_sessions");
        } catch (DataIntegrityViolationException failure) {
            for (String field : List.of("messages", "participants")) {
                Query legacyQuery = Query.query(Criteria.where("_id").is(teamId).and(field).type(10));
                mongoTemplate.updateFirst(legacyQuery, new Update().set(field, List.of()), ChatSession.class, "chat_sessions");
            }
            mongoTemplate.upsert(sessionQuery, update, ChatSession.class, "chat_sessions");
        }
    }

    private void handleAITrigger(String content) {
        if (aiRepliesInProgress.putIfAbsent(teamId, true) != null) {
            sendEvent(Map.of("type", "ERROR", "code", "AI_BUSY",
                    "message", "AI助手正在回答上一条请求。本次消息已发送到群聊，尚未提交给AI；请等待回复完成后直接重新发送问题，无需添加前缀。"));
            return;
        }
        broadcastEvent(teamId, Map.of("type", "AI_THINKING", "thinking", true));
        CompletableFuture.supplyAsync(() ->
                SpringContextUtil.getBean(TeamChatAssistant.class).generateTeamReply(teamId, userId, content))
                .orTimeout(60, TimeUnit.SECONDS)
                .whenComplete((reply, failure) -> {
                    try {
                        if (failure != null) throw new IllegalStateException("Team AI generation failed", failure);
                        if (!isAuthorized()) return;
                        String normalizedReply = contentSafetyService.filterGenerated(normalizeAiMessageContent(reply), "team-ai");
                        if (normalizedReply.isBlank()) throw new IllegalStateException("Team AI reply was empty");
                        ChatMessage aiMessage = ChatMessage.builder()
                                .senderId("ai_assistant")
                                .senderType("AI")
                                .content(normalizedReply)
                                .timestamp(new Date())
                                .build();
                        appendMessage(aiMessage);
                        sendAimessageToTeam(teamId, normalizedReply);
                    } catch (Exception exception) {
                        log.warn("队伍 {} AI回复生成失败", teamId);
                        broadcastEvent(teamId, Map.of("type", "ERROR", "code", "AI_REPLY_FAILED",
                                "message", "AI助手暂时未能回复，请稍后重新发送问题重试；已开启的连续对话无需添加前缀。"));
                    } finally {
                        aiRepliesInProgress.computeIfPresent(teamId, (currentTeam, active) -> {
                            broadcastEvent(teamId, Map.of("type", "AI_THINKING", "thinking", false));
                            return null;
                        });
                    }
                });
    }

    private void sendEvent(Map<String, Object> event) {
        try {
            sendMessage(objectMapper.writeValueAsString(event));
        } catch (IOException failure) {
            log.warn("队伍聊天事件序列化失败，队伍 {}", teamId);
        }
    }

    private static void broadcastEvent(String teamId, Map<String, Object> event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            for (TeamChatWebSocket socket : webSocketSet) {
                if (teamId.equals(socket.teamId)) {
                    socket.sendMessage(json);
                }
            }
        } catch (IOException exception) {
            log.warn("队伍聊天事件序列化失败", exception);
        }
    }

    @OnError
    public void onError(Session session, Throwable error) {
        if (session == null || !session.isOpen()) {
            onClose();
        }
        log.warn("队伍聊天连接异常，队伍 {}，用户 {}", teamId, userId);
    }

    // 发送消息给当前连接
    public synchronized void sendMessage(String message) {
        if (!isAuthorized()) {
            return;
        }
        try {
            this.session.getBasicRemote().sendText(message);
        } catch (IOException | IllegalStateException failure) {
            log.warn("队伍聊天消息发送失败，队伍 {}，用户 {}", teamId, userId);
        }
    }

    // 向指定队伍的所有成员广播消息
    private static void broadcastToTeam(String teamId, String senderUserId, String content, Date timestamp) {
        try {
            Map<String, Object> wrapper = new HashMap<>();
            wrapper.put("senderUserId", senderUserId);
            wrapper.put("type", "MESSAGE");
            wrapper.put("senderType", "HUMAN");
            wrapper.put("content", content);
            wrapper.put("timestamp", timestamp.getTime());
            wrapper.put("senderId", senderUserId);
            String json = objectMapper.writeValueAsString(wrapper);

            for (TeamChatWebSocket item : webSocketSet) {
                if (item.teamId.equals(teamId)) {
                    item.sendMessage(json);
                }
            }
        } catch (Exception failure) {
            log.warn("队伍聊天消息广播失败，队伍 {}", teamId);
        }
    }

    // 向指定用户发送消息
    public static void sendMessageToUser(String teamId, String userId, String message) {
        TeamChatWebSocket socket = connections.get(teamId + "_" + userId);
        if (socket != null) {
            socket.sendMessage(message);
        }
    }

    // 向指定队伍发送AI消息
    public static void sendAimessageToTeam(String teamId, String message) {
        try {
            Map<String, Object> aiMsg = new HashMap<>();
            aiMsg.put("type", "AI_MESSAGE");
            aiMsg.put("senderType", "AI");
            aiMsg.put("senderId", "ai_assistant");
            aiMsg.put("content", normalizeAiMessageContent(message));
            aiMsg.put("timestamp", System.currentTimeMillis());
            String json = objectMapper.writeValueAsString(aiMsg);

            for (TeamChatWebSocket item : webSocketSet) {
                if (item.teamId.equals(teamId)) {
                    item.sendMessage(json);
                }
            }
        } catch (Exception failure) {
            log.warn("队伍聊天助手消息广播失败，队伍 {}", teamId);
        }
    }

    static String normalizeAiMessageContent(String message) {
        if (message == null) {
            return "";
        }

        String normalized = message.trim();
        while (normalized.matches("^(AI助手|AI小智)\\s*[:：].*")) {
            normalized = normalized.replaceFirst("^(AI助手|AI小智)\\s*[:：]\\s*", "").trim();
        }
        return normalized;
    }

    private record AiConversationKey(String teamId, String userId) {}

    // 用于反序列化前端发送的消息

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ChatMessageDto {
        private String content;
        private String type;
        private String teamId;

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getTeamId() {
            return teamId;
        }

        public void setTeamId(String teamId) {
            this.teamId = teamId;
        }
    }
}

# 智能伙伴匹配平台

一个基于 Spring Boot、Vue 3 与 LangChain4j 的智能伙伴匹配系统。以 AI 智能伙伴匹配为核心，围绕“完善画像 -> 推荐伙伴 -> 建立连接 -> 组队协作”提供首页工作台、好友分组、通知中心、队伍公告/任务/活动、群聊 AI、多角色助手和安全中心。

本文说明当前源码中的功能、路由、接口与部署方式；完整数据字段、请求参数及 AI 实现边界见 [技术规格说明书](技术规格说明书.md)。文档描述不代表所有功能已完成运行验收。

## 项目概览

系统采用前后端分离架构：

- 后端：Spring Boot 3.2.6 + Java 17，提供 REST API、WebSocket、JWT 鉴权、MyBatis-Plus 持久化、LangChain4j AI 服务。
- 前端：Vue 3 + Vite + Element Plus，提供工作台、伙伴资料、匹配与分组、通知、队伍协作、AI 聊天、安全中心和统计页面。
- 存储：MySQL 保存业务关系数据，MongoDB 保存聊天记忆，Redis 缓存推荐结果并配合 Redisson 做并发控制，Pinecone 保存用户/队伍向量。
- AI：主要业务接入阿里 DashScope/Qwen 的同步、流式聊天及 Embedding 模型；配置中还保留 OpenAI-compatible 和 Ollama 接入项，不代表主业务正在使用它们。

## 核心功能

### 1. 用户认证

- 用户注册、登录、验证码校验。
- 登录成功后生成 JWT，前端保存在 `localStorage`。
- `/api/**` 请求默认需要 `Authorization: Bearer <token>`。
- WebSocket 连接通过查询参数携带 token。
- 登录、注册、验证码无需 token；其余 `/api/**` 入口由拦截器校验登录状态。改密或注销后旧 token 通过账户状态和 `token_version` 校验失效。

相关代码：

- `src/main/java/com/ithuangma/java/ai/langchain4j/Controller/UserController.java`
- `src/main/java/com/ithuangma/java/ai/langchain4j/interceptor/JwtInterceptor.java`
- `frontend/src/api/authService.js`

### 2. 用户画像

用户画像是推荐系统的基础，包含：

- MBTI 类型
- 标签
- 兴趣爱好
- 偏好设置
- 性格特征
- 沟通风格
- 头像地址
- 个人介绍（`introduction`，最多 500 字符）

画像保存后会被转成文本并写入向量库，用于相似用户、伙伴和队伍推荐。首页与画像页展示完整度提示，推荐卡片和伙伴卡片可跳转 `/users/:userId` 查看资料。本人画像编辑入口为 `/user-profile?edit=true`，他人在线状态与最近活跃时间按隐私设置展示。

相关接口：

- `POST /api/v1/user-profile`
- `GET /api/v1/user-profile/{userId}`
- `POST /api/v1/user-profile/batch`
- `PUT /api/v1/user-profile/{userId}/tags`
- `PUT /api/v1/user-profile/{userId}/mbti`
- `GET /api/v1/user-profile/{userId}/similar-users`
- `GET /api/v1/user-profile/{userId}/suitable-teams`
- `PUT /api/v1/user-profile/{userId}/avatar`

### 3. 多维智能匹配

系统不是只做关键词匹配，而是采用“向量召回 + 多维评分重排”的策略。

伙伴匹配维度：

- MBTI 匹配
- 兴趣标签语义相似度
- 爱好契合度
- 沟通风格

队伍匹配维度：

- MBTI 兼容性
- 兴趣标签语义相似度
- 性格特征
- 沟通风格

匹配类型支持：

- `friend`：交友
- `study`：学习
- `hobby`：兴趣
- `sports`：运动
- `game`：游戏
- `date`：恋爱

匹配类型是推荐评分的场景参数，不是多份好友关系。发送连接请求不再要求选择类型；同一对用户不能因类型不同重复建立有效连接。好友分组是个人整理方式，不改变匹配算法与评分。

相关代码：

- `src/main/java/com/ithuangma/java/ai/langchain4j/matching/MultiDimensionMatcher.java`
- `src/main/java/com/ithuangma/java/ai/langchain4j/matching/MbtiCompatibility.java`
- `src/main/java/com/ithuangma/java/ai/langchain4j/Service/Impl/PartnerMatchingServiceImpl.java`

### 4. 伙伴关系管理

用户可以获取推荐伙伴、发送匹配请求、接受/拒绝请求、查看已匹配伙伴、取消请求和解除匹配。请求身份取自 JWT，发送时只需提交 `toUserId` 与可选留言 `message`，不能替其他用户发起请求。

“我的伙伴”按用户关系展示，支持分组筛选及管理：

- 默认分组为学习伙伴、兴趣伙伴、运动伙伴、游戏伙伴和其他；“全部伙伴”是虚拟筛选，不是数据库中的分组。
- 可以新建、重命名、删除自定义分组，名称 1–20 字符，总数上限 30 个（含默认分组）；默认分组不可改名或删除。
- 一个伙伴关系可加入多个分组，双方的分组互不影响。分组只整理个人伙伴列表，不会加入队伍或创建群聊。
- 既有重复关系数据不会自动合并；当前逻辑限制新的重复连接。

相关接口：

- `GET /api/v1/partners/recommend/{userId}`
- `POST /api/v1/partners/request`
- `POST /api/v1/partners/accept/{requestId}`
- `POST /api/v1/partners/reject/{requestId}`
- `GET /api/v1/partners/matches/{userId}`
- `GET /api/v1/partners/pending/{userId}`
- `GET /api/v1/partners/sent/{userId}`
- `POST /api/v1/partners/cancel/{requestId}`
- `POST /api/v1/partners/unmatch/{relationId}`

前端页面：`frontend/src/views/PartnerMatching.vue`

### 5. AI 伙伴匹配助手

伙伴匹配模块额外提供一个可对话的 AI 助手：

- 用户可以通过自然语言询问推荐对象。
- AI 可调用 LangChain4j `@Tool` 查询推荐伙伴、已有关系、待处理请求及推荐队伍。
- 发起匹配、接受/拒绝请求、更新画像标签、加入队伍等写操作先生成待确认卡片，用户显式确认后才执行；确认时重新检查权限、请求版本及当前业务状态。
- `POST /api/v1/partners/chat` 使用 SSE 事件协议；安全检查会先收集完整回答再输出，不保证逐字显示。

相关代码：

- `src/main/java/com/ithuangma/java/ai/langchain4j/assistant/PartnerMatchingAgent.java`
- `src/main/java/com/ithuangma/java/ai/langchain4j/Tools/PartnerMatchingTools.java`
- `POST /api/v1/partners/chat`

### 6. 队伍管理与推荐

系统支持创建队伍、加入队伍、查看队伍、获取成员、基于画像推荐队伍。

队伍访问级别：

- `0`：公开队伍，可直接加入。
- `1`：审核队伍，需要通过匹配评分，当前阈值为 `0.6`。
- `2`：私有队伍，当前禁止从普通加入接口直接加入；完整的定向邀请流程尚未实现。

加入队伍时使用 Redisson 分布式锁防止重复加入。

相关接口：

- `POST /api/v1/teams`
- `POST /api/v1/teams/{teamId}/join`
- `GET /api/v1/teams/user/{userId}`
- `GET /api/v1/teams/all`
- `GET /api/v1/teams/{teamId}`
- `GET /api/v1/teams/match/{userId}`
- `GET /api/v1/teams/{teamId}/members`

前端页面：

- `frontend/src/views/TeamList.vue`
- `frontend/src/views/TeamCreate.vue`
- `frontend/src/views/TeamDetail.vue`

### 7. 实时队伍聊天

队伍聊天使用 WebSocket：

- 连接地址：`/websocket/team/{teamId}/{userId}?token=<JWT>`
- 普通用户消息写入 MongoDB `chat_sessions`。
- 消息广播给当前队伍在线成员。
- 点击助手按钮、发送 `AI_TRIGGER` 消息、使用 `@AI助手` 或以 `AI助手` 开头呼叫，可触发 AI 并开启连续对话；普通问号或泛泛提及“建议”不再触发。
- 连续对话状态按“队伍 + 当前成员”维护；开启后直接提问即可，点击“结束对话”只关闭自己的状态。多个成员可分别开启，但消息和回复仍是全队可见的群聊，不是独立私聊。
- 同一队伍同时只处理一个 AI 请求；忙碌时消息仍会进入群聊，并提示等待后重发，不会自动排队补答。
- 队伍名称、真实成员名单与人数以数据库为准，AI 助手作为虚拟角色单独说明，不将模型编造的名单作为事实。
- AI 回复同样会保存到 MongoDB 并广播。

WebSocket 控制事件为 `AI_CONVERSATION_START` / `AI_CONVERSATION_END`，服务器用 `AI_CONVERSATION` 回传当前成员状态。旧的群聊 AI HTTP 入口已停用并返回业务码 `410`，前端统一走 WebSocket。

相关代码：

- `src/main/java/com/ithuangma/java/ai/langchain4j/websocket/TeamChatWebSocket.java`
- `src/main/java/com/ithuangma/java/ai/langchain4j/Controller/TeamChatController.java`
- `frontend/src/api/websocket.js`

### 8. 多角色 AI 聊天

前端提供多智能体聊天入口：

| 智能体 | 前端 ID | 角色 | 接口 |
| --- | --- | --- | --- |
| 章志康 | `zhangzhikang` | 医疗助手 | `POST /api/xiaozhi/chat` |
| 杨楠 | `yangnan` | 购物助手 | `POST /api/shopping/chat` |
| 涂志兴 | `tuzhixing` | 恋爱助手 | `POST /api/love/chat` |
| 陈俊辉 | `learning` | 学习助手 | `POST /api/learning/chat` |

这些接口保留 `text/stream;charset=utf-8` 响应协议，具体角色按各自配置复用 LangChain4j 的记忆、RAG 和工具能力。内容安全会先汇总完整输出再检查，因此不保证逐字返回；该协议也不同于伙伴匹配助手的标准 SSE 事件。购物助手的订单工具、医疗助手的预约工具属于辅助示例能力，平台主线仍为伙伴匹配和队伍协作。

个人 AI 记忆使用 `role:userId:memoryId` 隔离，真实用户由后端从 JWT 获取。旧版纯数字记忆不会自动续接到新隔离空间，历史记录仍按原存储查询。

相关代码：

- `frontend/src/components/ChatWindow.vue`
- `frontend/src/config/agents.js`
- `src/main/java/com/ithuangma/java/ai/langchain4j/assistant`
- `src/main/java/com/ithuangma/java/ai/langchain4j/Tools`

### 9. 聊天历史与统计

聊天历史保存在 MongoDB，支持：

- 查询队伍聊天记录。
- 查询本人和某个 AI 的个人对话记录（不是用户对用户私聊）。
- 查询用户聊天统计。
- 清理本人过期个人 AI 记录，不提供任意清除全站或队伍记录的入口。

队伍历史仅成员可查询，个人 AI 历史和统计仅本人可查询；历史分页 `page` 从 0 开始，`size` 范围 1–100，清理保留天数范围 1–3650。

统计模块支持：

- 用户注册统计。
- AI 接口请求统计。
- 按角色查看 AI 请求量，并对比用户注册与接口请求统计。
- 近 3 天、7 天、30 天概览。

相关接口：

- `GET /api/v1/chat-history/team/{teamId}`
- `GET /api/v1/chat-history/user/{userId}/ai/{aiId}`
- `GET /api/v1/chat-history/user/{userId}/stats`
- `DELETE /api/v1/chat-history/cleanup`
- `GET /api/statistics/recent-three-days`
- `GET /api/statistics/recent-seven-days`
- `GET /api/statistics/recent-thirty-days`

### 10. 文件上传

通用上传接口将图片上传到阿里云 OSS。

- 接口：`POST /admin/common/upload`
- 支持类型：`jpg`、`jpeg`、`png`、`gif`、`webp`
- 大小限制：5 MB

### 11. 首页工作台与通知

- 首页汇总画像完整度、今日推荐伙伴、待处理连接请求、我的队伍和最近使用的助手。各区块有独立加载、空状态、失败提示及重试入口。
- 通知中心支持分页、未读筛选、未读数量、单条/全部已读，以及跳转相关请求或队伍。
- 关系与队伍协作相关操作通过现有通知服务记录业务通知；前端轮询获取未读数，不依赖独立的通知 WebSocket 服务。

### 12. 队伍轻协作

队伍详情页集中提供公告、任务看板、活动和实时群聊：

- 公告：成员可查看，队伍创建者/管理员可发布、修改和删除。
- 任务：成员可创建，创建者或管理员可编辑/删除，创建者、负责人或管理员可按 `todo -> doing -> done` 推进状态；支持队内负责人和截止时间。
- 活动：支持时间、地点、名额、报名、取消报名与取消活动；报名名单对队内成员展示，已开始的活动不再开放报名。
- 公告/任务/活动均按队伍校验成员权限，管理角色由 `team_member_relation.role` 判断（`admin`、`owner`、`creator`）。

### 13. AI 实用辅助

- 推荐理由：解释现有匹配分与维度结果，不修改评分算法。
- 破冰话术：结合双方画像生成开场白，可复制或填入申请留言，不会自动发送。
- 个人介绍：根据画像生成草稿，用户确认采用后仍需手动保存。
- 群聊总结、学习/协作计划：基于队伍资料与有限聊天记录生成建议，不自动建任务、发布公告或发送通知。

### 14. 安全中心与使用边界

- 拉黑：支持黑名单管理，双向过滤推荐并阻止新连接请求及接受旧待处理请求；不自动删除既有关系，也不隔离共同队伍中的群聊。
- 举报：可提交类型和说明，记录为待处理；当前不包含管理员举报处理后台。
- 隐私：分别控制在线状态、最近活跃、陌生人匹配和队伍邀请偏好；用户对用户私聊未实现，陌生人私信开关保持关闭，队伍邀请偏好也不代表完整邀请流程已实现。
- 账号安全：校验当前密码后修改密码；输入密码和“注销账号”执行逻辑停用。有其他成员的队伍仍由本人管理时会阻止注销。
- 内容安全：按 `src/main/resources/content-safety.properties` 中的词表执行输入归一化、一般词遮罩、高风险拒绝及 AI 输出安全兜底；这是基础规则过滤，不是完整内容审核服务。
- 退出、改密、注销或登录态失效时，前端统一清理会话、请求、流式连接、WebSocket 和轮询。

用户对用户私聊、音视频、复杂社区、复杂推荐训练、完整定向队伍邀请及管理员举报后台均不属于当前已实现功能。

## 系统架构

```text
┌──────────────────────────┐
│ Vue 3 + Vite 前端         │
│ 工作台 / 匹配 / 协作 / 安全 │
└─────────────┬────────────┘
              │ HTTP + WebSocket
┌─────────────▼────────────┐
│ Spring Boot 后端          │
│ Controller / Service / AI │
└──────┬────────┬──────────┘
       │        │
       │        ├── LangChain4j + DashScope/Qwen
       │        ├── Pinecone / InMemory 向量库
       │        └── Ollama 本地模型配置
       │
┌──────▼────────┬───────────────┬──────────────┐
│ MySQL          │ MongoDB        │ Redis         │
│ 用户/关系/协作 │ 聊天会话/记忆   │ 推荐缓存/锁    │
└───────────────┴───────────────┴──────────────┘
```

## 技术栈

后端：

- Java 17
- Spring Boot 3.2.6
- Spring MVC / WebFlux / WebSocket
- LangChain4j 1.0.0-beta3
- MyBatis-Plus 3.5.11
- MySQL
- MongoDB
- Redis + Redisson
- Pinecone
- Knife4j / OpenAPI
- JWT
- 阿里云 DashScope / OSS

前端：

- Vue 3.5
- Vite 5
- Vue Router 4
- Element Plus
- Axios
- ECharts
- Font Awesome

## 目录结构

```text
.
├── frontend/                         # Vue 3 前端工程
│   ├── src/api/                      # 前端 API 封装
│   ├── src/components/               # 通用组件与聊天组件
│   ├── src/views/                    # 页面视图
│   ├── src/router/                   # 前端路由
│   └── vite.config.js                # Vite 代理配置
├── sql/                              # MySQL 建表脚本，18 文件 / 18 张表
├── src/main/java/.../Controller/     # REST 控制器
├── src/main/java/.../Service/        # 业务服务接口
├── src/main/java/.../Service/Impl/   # 业务服务实现
├── src/main/java/.../assistant/      # LangChain4j AI Service
├── src/main/java/.../Tools/          # LangChain4j 工具调用
├── src/main/java/.../Config/         # 模型、记忆、Redis、WebSocket 等配置
├── src/main/java/.../matching/       # 多维匹配算法
├── src/main/java/.../websocket/      # 队伍聊天 WebSocket
├── src/main/resources/mapper/        # MyBatis XML Mapper
├── src/main/resources/*prompt*.txt   # 各智能体提示词模板
├── src/main/resources/content-safety.properties # 基础内容安全词表
├── src/test/java/...                 # AI、RAG、Mongo、向量等测试
├── pom.xml                           # Maven 后端依赖
└── 技术规格说明书.md                  # 数据模型、接口与 AI 能力
```

## 环境要求

基础环境：

- JDK 17+
- Maven 3.8+
- Node.js 18+
- npm
- MySQL 8.0+
- MongoDB 6.0+
- Redis

外部服务：

- 阿里云 DashScope API Key
- Pinecone API Key，可选；禁用或未提供 Key 时回退到内存向量库，见下方配置
- 阿里云 OSS AccessKey，可选；仅上传功能需要
- Ollama，可选；配置文件保留本地模型接入项，当前队伍聊天默认使用 DashScope 同步模型

## 配置说明

主要配置文件：`src/main/resources/application.properties`

关键配置项（示例占位值须替换为本地实际配置，不要提交真实凭据）：

```properties
server.port=8080

spring.datasource.url=jdbc:mysql://localhost:3306/guiguxiaozhi?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
spring.datasource.username=root
spring.datasource.password=<你的 MySQL 密码>

spring.data.mongodb.uri=mongodb://localhost:27017/chat_memory_db

spring.data.redis.host=localhost
spring.data.redis.port=6379
spring.data.redis.database=6
spring.data.redis.password=<你的 Redis 密码，无密码时按环境删除>

langchain4j.community.dashscope.chat-model.api-key=${DASH_SCOPE_API_KEY}
langchain4j.community.dashscope.chat-model.model-name=${DASH_SCOPE_CHAT_MODEL_NAME:qwen4-max}
langchain4j.community.dashscope.streaming-chat-model.api-key=${DASH_SCOPE_API_KEY}
langchain4j.community.dashscope.streaming-chat-model.model-name=${DASH_SCOPE_STREAMING_MODEL_NAME:${langchain4j.community.dashscope.chat-model.model-name}}
team-chat.ai.model-name=${TEAM_CHAT_MODEL_NAME:${langchain4j.community.dashscope.chat-model.model-name}}
langchain4j.community.dashscope.embedding-model.api-key=${DASH_SCOPE_API_KEY}
langchain4j.community.dashscope.embedding-model.model-name=qwen3.7-text-embedding-flash
pinecone.enabled=true
pinecone.api.key=${PINECONE_API_KEY}

sky.aliyun.oss.endpoint=https://oss-cn-beijing.aliyuncs.com
sky.aliyun.oss.bucketName=<你的 Bucket 名称>
sky.aliyun.oss.region=cn-beijing
```

需要设置的环境变量：

```bash
DASH_SCOPE_API_KEY=你的 DashScope Key
PINECONE_API_KEY=你的 Pinecone Key
OSS_ACCESS_KEY_ID=你的阿里云 OSS AccessKey ID
OSS_ACCESS_KEY_SECRET=你的阿里云 OSS AccessKey Secret
```

Windows PowerShell 示例：

```powershell
$env:DASH_SCOPE_API_KEY="你的 DashScope Key"
$env:PINECONE_API_KEY="你的 Pinecone Key"
$env:OSS_ACCESS_KEY_ID="你的 OSS AccessKey ID"
$env:OSS_ACCESS_KEY_SECRET="你的 OSS AccessKey Secret"
```

模型额度用完后，可修改聊天模型配置或设置 `DASH_SCOPE_CHAT_MODEL_NAME` 并重启后端。流式模型与队伍模型默认跟随它；如果单独设置了 `DASH_SCOPE_STREAMING_MODEL_NAME` 或 `TEAM_CHAT_MODEL_NAME`，也要同步修改或取消覆盖。队伍助手会在每次同步请求中传入配置的模型名。上述名称是当前配置值，不保证对应账户/地域可用，须使用实际有权限的模型。

Embedding 模型与聊天模型独立，不应随聊天额度切换；更换 Embedding 模型时须核对向量维度、索引和已有向量兼容性。无 Pinecone 时可设置 `pinecone.enabled=false`；若当前配置仍含 `${PINECONE_API_KEY}` 占位符，也需提供空值环境变量或将该配置改为空以完成属性解析。内存向量库不持久化，画像向量生成仍依赖 Embedding 服务。

## 数据库初始化

### 新环境

MySQL 使用 `guiguxiaozhi` 数据库/架构。JDBC URL 中 `/guiguxiaozhi` 指数据库名，不是 IDE 里可自定义的数据源连接名称。先创建并选中数据库：

```sql
CREATE DATABASE IF NOT EXISTS guiguxiaozhi DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE guiguxiaozhi;
```

`sql/` 当前包含 17 份建表文件，共 18 张业务表；`team_activity.sql` 同时创建活动及报名表。建议按下表顺序在同一目标库执行，优先创建外键依赖的父表：

| 顺序 | 脚本 | 表与用途 |
| --- | --- | --- |
| 1 | `sql/sys_user.sql` | `sys_user`：账户、在线状态、最近活跃、账号状态、令牌版本 |
| 2 | `sql/user_profile.sql` | `user_profile`：画像、`avatar` 头像、`introduction` 个人介绍 |
| 3 | `sql/pair_relation.sql` | `pair_relation`：连接请求、关系状态、历史类型、`request_version` |
| 4 | `sql/team_profile.sql` | `team_profile`：队伍名称、约束、访问级别和向量 ID |
| 5 | `sql/team_member_relation.sql` | `team_member_relation`：成员、角色与入队时间 |
| 6 | `sql/statistics.sql` | `statistics`：注册和接口请求统计 |
| 7 | `sql/shopping_order.sql` | `shopping_order`：购物助手示例订单 |
| 8 | `sql/appointment.sql` | `appointment`：医疗助手示例预约 |
| 9 | `sql/notification.sql` | `notification`：通知、已读状态、业务目标 |
| 10 | `sql/friend_group.sql` | `friend_group`：当前用户的默认/自定义好友分组 |
| 11 | `sql/friend_group_member.sql` | `friend_group_member`：分组和伙伴关系的关联 |
| 12 | `sql/team_announcement.sql` | `team_announcement`：队伍公告与置顶 |
| 13 | `sql/team_task.sql` | `team_task`：队伍任务、负责人、截止时间、状态 |
| 14 | `sql/team_activity.sql` | `team_activity`、`team_activity_member`：活动和报名 |
| 15 | `sql/user_block.sql` | `user_block`：有方向的拉黑记录，业务按双向阻断 |
| 16 | `sql/user_report.sql` | `user_report`：举报提交与待处理状态 |
| 17 | `sql/user_privacy_setting.sql` | `user_privacy_setting`：在线、活跃、匹配、私信和队邀偏好 |

部分旧脚本含示例数据且没有 `IF NOT EXISTS`，不是可以随意重复执行的幂等迁移。执行前确认库名、现有表与示例数据是否需要保留；不要在已有业务库中批量重跑全部脚本。部分脚本使用 MySQL 8 的排序规则，因此按 MySQL 8 环境部署。

### 已有数据库

当前完整建表定义已包含新增字段，但 `CREATE TABLE IF NOT EXISTS` 不会替已存在的表补字段。已有库应先核对结构，再手动执行所需的增量变更；仓库目前没有保留阶段五、六的临时升级脚本。重点核对：

- `sys_user`：`online_status`、`last_active_time`、`account_status`（默认 `active`）、`token_version`（默认 `0`）。
- `user_profile`：`avatar`（正确拼写，不是 `avater`）、`introduction`（`VARCHAR(500)`）。
- `pair_relation`：`request_version`（`BIGINT`，默认 `1`）。
- 通知、分组、公告、任务、活动及安全相关表是否已创建。

### 非关系型存储

- MongoDB 默认库为 `chat_memory_db`，聊天历史使用 `chat_sessions` 集合，无需执行 MySQL 建表脚本；个人 AI 记忆由项目中的记忆存储组件管理。
- Redis 保存推荐缓存并供 Redisson 使用，无需 MySQL 建表。
- Pinecone 在 `EmbeddingStoreConfig` 中使用以下索引；禁用、缺少 Key 或初始化失败时可回退内存库：

- Index：`friendmatch-index`
- Namespace：`friendmatch-namespace`

## 启动项目

### 1. 启动后端

推荐在 IDE 中运行主类：

```text
src/main/java/com/ithuangma/java/ai/langchain4j/AIAssistantApp.java
```

也可在根目录使用已配置的 Spring Boot Maven 插件启动：

```bash
mvn spring-boot:run
```

后端默认地址：

```text
http://localhost:8080
```

Knife4j 接口文档：

```text
http://localhost:8080/doc.html
```

### 2. 启动前端

```bash
cd frontend
npm install
npm run dev
```

前端默认地址通常为：

```text
http://localhost:5173
```

Vite 已配置代理：

- `/api` -> `http://localhost:8080`
- `/admin` -> `http://localhost:8080`
- `/websocket` -> `ws://localhost:8080`

## 前端页面

| 路由 | 页面 | 功能 |
| --- | --- | --- |
| `/login` | 登录 | 用户登录、验证码 |
| `/register` | 注册 | 用户注册 |
| `/home` | 首页工作台 | 画像完整度、今日推荐、待处理请求、我的队伍、最近助手 |
| `/chat` | AI 聊天 | 多角色 AI 助手对话 |
| `/statistics` | 数据分析 | 注册/API 请求统计图表 |
| `/teams` | 队伍列表 | 查看、加入、匹配队伍 |
| `/teams/create` | 创建队伍 | 新建队伍 |
| `/teams/:id` | 队伍详情 | 成员、群聊、连续 AI 对话、公告、任务、活动、AI 总结/计划 |
| `/user-profile` | 本人画像 | 画像展示、完整度、头像；`?edit=true` 进入编辑与 AI 介绍草稿 |
| `/partners` | 伙伴匹配 | AI 推荐与待确认操作、推荐伙伴、我的伙伴、收发请求、分组筛选 |
| `/users/:userId` | 用户资料 | 画像、在线信息、申请连接、分组及安全操作 |
| `/notifications` | 通知中心 | 通知列表、未读筛选、已读处理、业务跳转 |
| `/friend-groups` | 好友分组 | 分组管理、分组内伙伴及多分组归属 |
| `/safety` | 安全中心 | 隐私、黑名单、改密、注销账号 |
| `/chat-history` | 聊天历史 | 查询队伍/个人 AI 记录与本人过期记录清理 |

除登录、注册外，上述业务路由均需要登录。`/` 根据登录态跳转 `/home` 或 `/login`，未知路径重定向 `/home` 后执行登录守卫。没有主页侧边栏的详情/编辑页面使用返回导航；`?edit=true` 是查询参数，不是独立路由。

## 主要接口索引

以下均为后端路径。REST 入口以当前 Controller 为准，详细字段与权限见 [技术规格说明书](技术规格说明书.md)。除公开认证入口与上传的特殊边界外，请求需携带 `Authorization: Bearer <JWT>`；涉及本人数据的 `userId` 不能用于访问其他用户的受限数据。

| 模块 | 方法与路径 | 说明 |
| --- | --- | --- |
| 认证 | `GET /api/user/captcha`；`POST /api/user/register`；`POST /api/user/login` | 公开入口 |
| 用户资料 | `GET /api/user/{userId}`；`GET /api/user/list`；`POST /api/user/batch` | 登录后查询资料与批量身份信息 |
| 画像 | `POST /api/v1/user-profile`；`GET /api/v1/user-profile/{userId}`；`POST /api/v1/user-profile/batch` | 保存本人画像、读取画像 |
| 画像字段 | `PUT /api/v1/user-profile/{userId}/tags`；`PUT /api/v1/user-profile/{userId}/mbti`；`PUT /api/v1/user-profile/{userId}/avatar` | 仅修改本人 |
| 画像推荐 | `GET /api/v1/user-profile/{userId}/similar-users`；`GET /api/v1/user-profile/{userId}/suitable-teams` | 相似用户推荐校验本人；适合队伍按指定用户画像查询 |
| 伙伴推荐 | `GET /api/v1/partners/recommend/{userId}` | 查询参数 `matchType`、`limit`（1–50） |
| 连接请求 | `POST /api/v1/partners/request` | JSON：`{"toUserId":2,"message":"想和你交流学习"}`，不提交类型 |
| 请求处理 | `POST /api/v1/partners/accept/{requestId}`；`POST /api/v1/partners/reject/{requestId}`；`POST /api/v1/partners/cancel/{requestId}` | 接收方接受/拒绝，发送方取消 |
| 伙伴列表 | `GET /api/v1/partners/matches/{userId}`；`GET /api/v1/partners/pending/{userId}`；`GET /api/v1/partners/sent/{userId}` | 本人的关系、收到和发出的请求 |
| 解除连接 | `POST /api/v1/partners/unmatch/{relationId}` | 当前关系参与方解除 |
| 匹配 AI | `POST /api/v1/partners/chat` | SSE：`message`、`done`、`error` 事件 |
| AI 待确认操作 | `GET /api/v1/partners/ai-actions`；`POST /api/v1/partners/ai-actions/{actionId}/confirm`；`DELETE /api/v1/partners/ai-actions/{actionId}` | 均需查询参数 `memoryId`，按用户与会话隔离 |
| 队伍 | `POST /api/v1/teams`；`POST /api/v1/teams/{teamId}/join` | 创建、加入 |
| 队伍查询 | `GET /api/v1/teams/all`；`GET /api/v1/teams/user/{userId}`；`GET /api/v1/teams/{teamId}`；`GET /api/v1/teams/{teamId}/members`；`GET /api/v1/teams/match/{userId}` | 列表、我的队伍、详情、成员、推荐 |
| 公告 | `GET /api/v1/teams/{teamId}/announcements`；`POST /api/v1/teams/{teamId}/announcements`；`PUT /api/v1/teams/{teamId}/announcements/{announcementId}`；`DELETE /api/v1/teams/{teamId}/announcements/{announcementId}` | 成员读、管理者写 |
| 任务 | `GET /api/v1/teams/{teamId}/tasks`；`POST /api/v1/teams/{teamId}/tasks`；`PUT /api/v1/teams/{teamId}/tasks/{taskId}`；`DELETE /api/v1/teams/{teamId}/tasks/{taskId}`；`PATCH /api/v1/teams/{teamId}/tasks/{taskId}/status` | 列表可按 `status` 筛选，更新状态单独授权 |
| 活动 | `GET /api/v1/teams/{teamId}/activities`；`POST /api/v1/teams/{teamId}/activities`；`GET /api/v1/teams/{teamId}/activities/{activityId}` | 列表、创建、详情 |
| 活动参与 | `POST /api/v1/teams/{teamId}/activities/{activityId}/join`；`DELETE /api/v1/teams/{teamId}/activities/{activityId}/join`；`POST /api/v1/teams/{teamId}/activities/{activityId}/cancel` | 报名、取消报名、取消活动 |
| 分组管理 | `GET /api/v1/friend-groups`；`POST /api/v1/friend-groups`；`PUT /api/v1/friend-groups/{id}`；`DELETE /api/v1/friend-groups/{id}` | 新建/改名 JSON：`{"name":"毕设伙伴"}` |
| 伙伴归组 | `GET /api/v1/friend-groups/relation/{relationId}`；`PUT /api/v1/friend-groups/relation/{relationId}`；`GET /api/v1/friend-groups/{id}/relations` | 更新归组 JSON：`{"groupIds":[1,2]}` |
| 通知 | `GET /api/v1/notifications`；`GET /api/v1/notifications/unread-count`；`PUT /api/v1/notifications/{id}/read`；`PUT /api/v1/notifications/read-all` | 列表参数 `page`（从 1 开始）、`size`、`unreadOnly` |
| 推荐理由/破冰 | `POST /api/v1/ai/partners/{targetUserId}/reason`；`POST /api/v1/ai/partners/{targetUserId}/icebreaker` | 可选 JSON：`{"matchType":"friend"}` |
| 介绍草稿 | `POST /api/v1/ai/profile/introduction` | 可选提交 `profile` 对象中的画像字段，不直接保存 |
| 队伍总结/计划 | `POST /api/v1/ai/teams/{teamId}/summary`；`POST /api/v1/ai/teams/{teamId}/plan` | 仅成员；总结无需请求体，计划须提交 JSON：`{"goal":"完成本周学习任务"}` |
| 隐私 | `GET /api/v1/safety/privacy`；`PUT /api/v1/safety/privacy` | 更新五个布尔偏好字段 |
| 拉黑 | `GET /api/v1/safety/blocks`；`POST /api/v1/safety/blocks`；`DELETE /api/v1/safety/blocks/{targetUserId}` | 本人黑名单 |
| 举报/关系状态 | `POST /api/v1/safety/reports`；`GET /api/v1/safety/users/{targetUserId}/relationship` | 举报及目标用户的安全关系状态 |
| 账号安全 | `GET /api/v1/safety/account`；`POST /api/v1/safety/account/password`；`POST /api/v1/safety/account/deactivate` | 账户状态、改密、逻辑注销 |
| 聊天历史 | `GET /api/v1/chat-history/team/{teamId}`；`GET /api/v1/chat-history/user/{userId}/ai/{aiId}`；`GET /api/v1/chat-history/user/{userId}/stats`；`DELETE /api/v1/chat-history/cleanup` | 权限与分页见聊天历史说明 |
| 个人 AI | `POST /api/xiaozhi/chat`；`POST /api/shopping/chat`；`POST /api/love/chat`；`POST /api/learning/chat` | JSON：`{"memoryId":1,"message":"你好"}`；身份由 JWT 决定 |
| 统计 | `GET /api/statistics/user-register`；`GET /api/statistics/api-request`；`GET /api/statistics/all-api-requests`；`GET /api/statistics/comparison` | 按日期区间统计；`api-request` 另需 `apiType`，`comparison` 对比注册与请求量 |
| 近期统计 | `GET /api/statistics/recent-three-days`；`GET /api/statistics/recent-seven-days`；`GET /api/statistics/recent-thirty-days` | 近期概览 |
| 图片上传 | `POST /admin/common/upload` | `multipart/form-data`，字段 `file`，见上传鉴权边界 |

队伍聊天通道：`/websocket/team/{teamId}/{userId}?token=<JWT>`。服务端校验 token、路径中的本人身份及队伍成员资格，并在收发期间校验账户有效性。已停用的 `POST /api/v1/chat/team/{teamId}/ai-response`、`POST /api/v1/team-ai/reply/{teamId}/{userId}`、`POST /api/v1/team-ai/join-conversation/{teamId}` 不应再用于触发回复。

## API 响应格式

项目主要使用统一响应结构：

```json
{
  "code": 200,
  "message": "success",
  "data": {}
}
```

前端 `frontend/src/api/httpClient.js` 会拦截响应：

- 当 `code !== 200` 时按业务错误处理。
- 当 HTTP 状态为 `401`，或业务码为 `401` / `40100` 时，清理对应登录态并跳转登录页。

AI 实用接口返回 `Result<AiGeneratedContent>`，可包含 `title`、`content`、`opening`、`matchScore`、`dimensionScores`、`messageCount`，字段按场景使用。伙伴 SSE、四个个人 AI 的文本流及 WebSocket 事件不使用普通 `Result` 成功包裹，不应交给普通 JSON 响应解析器处理。

## 开发注意事项

- `src/main/resources/application.properties` 中包含本地 MySQL、Redis、OSS 默认配置，部署前请按实际环境修改。
- Pinecone 可禁用或回退到 `InMemoryEmbeddingStore`，但 Embedding 生成仍依赖 `DASH_SCOPE_API_KEY`；回退不意味着无需配置模型服务。
- JWT 密钥当前在应用启动时随机生成，服务重启后旧 token 会失效。
- `pom.xml` 已声明 Lombok 与 `spring-boot-maven-plugin`；IDE 仍需启用注解处理，后端使用 Java 17。
- 现有数据库不能靠重复执行完整建表文件补字段；按数据库初始化章节核对结构。
- 前端上传头像时调用 `/admin/common/upload`，该路径不在 `/api/**` JWT 拦截规则内，但前端仍会附带 token。
- 安全功能仅覆盖已实现的权限与规则，不代表已完成全系统安全审计；不要把待确认卡片、隐私偏好或基础词表描述为不存在的业务流程或完整风控。

## 测试

后端测试位于：

```text
src/test/java/com/ithuangma/java/ai/langchain4j
```

覆盖方向包括：

- LLM 调用
- Prompt 测试
- RAG 测试
- Embedding 测试
- MongoDB CRUD
- 预约工具
- 向量初始化
- 账户状态与令牌版本、隐私与拉黑、内容安全、AI 写操作确认、群聊事实及权限

运行测试：

```bash
mvn test
```

如果本地没有配置 DashScope、MongoDB、MySQL、Redis、Pinecone 等依赖服务，部分集成测试可能无法通过。

前端提供 `npm run build` 与 `npm run preview`，当前 `package.json` 没有 `test` 或 `lint` 脚本。本次阶段七仅更新文档，不运行后端测试、前端构建、数据库脚本或真实 AI 调用，功能验收由手工测试完成。

## 许可证

项目根目录包含 `LICENSE` 文件，请以其中内容为准。

package com.leslie.modules.chat.service;

import com.leslie.modules.chat.config.ChatMemoryProperties;
import com.leslie.modules.chat.listener.MemoryCompressRabbitProducer;
import com.leslie.modules.chat.tools.DebateAgentTool;
import com.leslie.modules.chat.tools.DiscoveryAgentTool;
import com.leslie.modules.chat.tools.HybridSearchTool;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.core.io.Resource;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * ChatAgentService 单元测试
 * <p>
 * 纯 Mockito 测试，不启动 Spring 上下文，不需要数据库。
 * Mock ChatClient 的流式调用链，验证各种场景下的行为。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ChatAgentService 流式聊天测试")
class ChatAgentServiceTest {

    // ========== ChatClient 调用链 Mock ==========
    @Mock
    private ChatClient.Builder chatClientBuilder;
    @Mock
    private ChatClient chatClient;
    @Mock
    private ChatClient.ChatClientRequestSpec requestSpec;
    @Mock
    private ChatClient.StreamResponseSpec streamSpec;

    // ========== 工具 Mock ==========
    @Mock
    private HybridSearchTool searchTool;
    @Mock
    private DiscoveryAgentTool discoveryAgentTool;

    @Mock
    private DebateAgentTool debateAgentTool;

    // ========== 记忆相关 Mock ==========
    @Mock
    private ChatMemory chatMemory;
    @Mock
    private MemoryExtractionService memoryService;
    @Mock
    private MemoryCompressRabbitProducer compressProducer;
    @Mock
    private ChatMemoryProperties memoryProps;

    // ========== 持久化 Mock ==========
    @Mock
    private MessagePersistenceService persistenceService;

    // ========== 系统提示词 Resource Mock ==========
    @Mock
    private Resource systemPromptResource;

    @InjectMocks
    private ChatAgentService chatAgentService;

    @BeforeEach
    void setUp() {
        // --- ChatClient.Builder 链 ---
        // defaultAdvisors(Advisor...) 使用 any(Advisor[].class) 匹配 varargs 版本避免重载歧义
        when(chatClientBuilder.defaultAdvisors(any(org.springframework.ai.chat.client.advisor.api.Advisor[].class)))
                .thenReturn(chatClientBuilder);
        when(chatClientBuilder.build()).thenReturn(chatClient);

        // --- ChatClient → prompt() 返回 ChatClientRequestSpec ---
        when(chatClient.prompt()).thenReturn(requestSpec);

        // --- ChatClientRequestSpec 流式调用链（Builder 模式，各方法返回自身）---
        // advisors(Consumer<AdvisorSpec>) 使用 any(Consumer.class) 匹配避免重载歧义
        when(requestSpec.advisors(any(Consumer.class))).thenReturn(requestSpec);
        // system / tools 是条件调用，标记 lenient 避免 UnnecessaryStubbing
        lenient().when(requestSpec.system(anyString())).thenReturn(requestSpec);
        lenient().when(requestSpec.tools(any(), any())).thenReturn(requestSpec);
        lenient().when(requestSpec.tools(any(), any(), any())).thenReturn(requestSpec);
        lenient().when(requestSpec.tools(any())).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.stream()).thenReturn(streamSpec);

        // --- StreamResponseSpec → content() 返回 Flux<String> ---
        when(streamSpec.content()).thenReturn(Flux.just("你好", "，", "这是", "AI", "回复"));

        // --- 持久化 ---
        // wrapAndPersist 原样透传 Flux（不做额外处理）
        when(persistenceService.wrapAndPersist(anyString(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));

        // --- 记忆服务 ---
        when(memoryService.retrieveRelevantMemories(anyString(), anyString())).thenReturn("");

        // --- 系统提示词（@InjectMocks 走构造函数时 Resource 未 stub，用反射覆盖）---
        ReflectionTestUtils.setField(chatAgentService, "systemPrompt",
                "你是一个专业的时政材料分析平台智能助手。");
    }

    // ==================== 测试用例 ====================

    @Test
    @DisplayName("基本流式对话 - 不启用知识库，无 conversationId")
    void shouldStreamChatWithoutKnowledgeBase() {
        // 执行
        Flux<String> result = chatAgentService.chatStream("今天有什么新闻？", false, null);

        // 收集流式输出
        List<String> chunks = result.collectList().block();

        // 验证
        assertThat(chunks).isNotNull();
        String fullText = String.join("", chunks);
        assertThat(fullText).isEqualTo("你好，这是AI回复");

        // 验证已注册 discovery + debate 工具（不含 searchTool）
        verify(requestSpec).tools(discoveryAgentTool, debateAgentTool);
        // 验证用户消息已持久化
        verify(persistenceService).saveUserMessage(anyString(), eq("今天有什么新闻？"));
        verify(persistenceService).wrapAndPersist(anyString(), any());
    }

    @Test
    @DisplayName("启用知识库时注册两个工具")
    void shouldRegisterToolsWhenKnowledgeBaseEnabled() {
        // 执行
        Flux<String> result = chatAgentService.chatStream("分析最新政策", true, null);
        List<String> chunks = result.collectList().block();

        // 验证工具已注册（3 个：search + discovery + debate）
        verify(requestSpec).tools(searchTool, discoveryAgentTool, debateAgentTool);
        assertThat(chunks).isNotEmpty();
    }

    @Test
    @DisplayName("指定 conversationId 时正确传递")
    void shouldUseProvidedConversationId() {
        String cid = "test-conv-123";

        Flux<String> result = chatAgentService.chatStream("你好", false, cid);
        result.collectList().block();

        // 验证 conversationId 传递到持久化层
        verify(persistenceService).saveUserMessage(eq(cid), anyString());
        verify(persistenceService).wrapAndPersist(eq(cid), any());
    }

    @Test
    @DisplayName("空 conversationId 时自动生成 UUID")
    void shouldAutoGenerateConversationIdWhenBlank() {
        Flux<String> result = chatAgentService.chatStream("测试", false, "");
        result.collectList().block();

        // 验证使用了非空的 conversationId
        verify(persistenceService).saveUserMessage(argThat(cid -> cid != null && !cid.isBlank()), anyString());
    }

    @Test
    @DisplayName("空问题返回错误提示")
    void shouldReturnErrorForBlankQuestion() {
        Flux<String> result = chatAgentService.chatStream("   ", false, null);
        List<String> chunks = result.collectList().block();

        assertThat(chunks).isNotNull();
        String fullText = String.join("", chunks);
        assertThat(fullText).isEqualTo("问题不能为空");

        // 空问题不触发 ChatClient 调用
        verifyNoInteractions(chatClientBuilder);
        verifyNoInteractions(persistenceService);
    }

    @Test
    @DisplayName("流式错误时触发 onErrorResume")
    void shouldHandleStreamError() {
        // 模拟流式输出中发生错误
        when(streamSpec.content()).thenReturn(
                Flux.just("前半段")
                        .concatWith(Flux.error(new RuntimeException("AI 服务异常")))
        );

        Flux<String> result = chatAgentService.chatStream("触发异常", false, null);
        List<String> chunks = result.collectList().block();

        // 错误被 onErrorResume 捕获，返回错误提示
        assertThat(chunks).isNotNull();
        String fullText = String.join("", chunks);
        assertThat(fullText).contains("【错误】");
    }

    @Test
    @DisplayName("长期记忆有内容时注入 system prompt")
    void shouldInjectLongTermMemoryWhenAvailable() {
        // 模拟检索到相关记忆
        when(memoryService.retrieveRelevantMemories(anyString(), anyString()))
                .thenReturn("【历史结论】上次讨论认为该政策利好新能源板块");

        Flux<String> result = chatAgentService.chatStream("继续分析", false, null);
        result.collectList().block();

        // 验证长期记忆注入了 system prompt
        verify(requestSpec).system(contains("利好新能源板块"));
    }

    @Test
    @DisplayName("token 超阈值时触发异步压缩")
    void shouldTriggerCompressWhenTokenExceedsThreshold() {
        // 模拟内存中有大量消息，超过阈值
        // ChatMemory.get() 返回大量消息使 token 估算超过阈值
        when(memoryProps.maxContextTokens()).thenReturn(100);
        when(memoryProps.compressThreshold()).thenReturn(0.7);
        when(chatMemory.get(anyString())).thenReturn(
                List.of(
                        new org.springframework.ai.chat.messages.AssistantMessage("a".repeat(200)), // ~100 token
                        new org.springframework.ai.chat.messages.UserMessage("b".repeat(200))       // ~100 token
                )
        );

        Flux<String> result = chatAgentService.chatStream("问题", false, "test-cid");
        result.collectList().block();

        // 验证异步压缩任务已发送
        verify(compressProducer).sendCompressTask("test-cid");
    }

    @Test
    @DisplayName("token 未超阈值时不触发压缩")
    void shouldNotTriggerCompressWhenTokenBelowThreshold() {
        when(memoryProps.maxContextTokens()).thenReturn(3000);
        when(memoryProps.compressThreshold()).thenReturn(0.7);
        when(chatMemory.get(anyString())).thenReturn(List.of());

        Flux<String> result = chatAgentService.chatStream("简短问题", false, "test-cid");
        result.collectList().block();

        // 未达到阈值，不触发压缩
        verify(compressProducer, never()).sendCompressTask(anyString());
    }
}

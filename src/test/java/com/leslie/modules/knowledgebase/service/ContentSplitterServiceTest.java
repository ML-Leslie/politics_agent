package com.leslie.modules.knowledgebase.service;

import com.leslie.common.config.SplitterConfigProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ContentSplitterService 手动集成测试
 * <p>
 * 不依赖 Spring 容器，直接构造组件并手动调用 init/destroy。
 * 需要 ONNX 模型文件在 ~/models/bge-small-zh-v1.5/ 目录下。
 */
class ContentSplitterServiceTest {

    private static ContentSplitterService service;

    @BeforeAll
    static void setUp() {
        // 手动构造配置
        SplitterConfigProperties config = new SplitterConfigProperties();
        config.setModelPath(System.getProperty("user.home") + "/models/bge-small-zh-v1.5/model_quantized.onnx");
        config.setTokenizerPath(System.getProperty("user.home") + "/models/bge-small-zh-v1.5/tokenizer.json");
        config.setSimilarityThreshold(0.6);
        config.setMinChunkSentences(3);
        config.setMaxChunkSentences(15);
        config.setMaxChunkChars(2000);
        config.setEnableKeywordExtraction(true);
        config.setKeywordTopN(5);

        // 手动构造关键词服务
        KeywordsExtractionService keywordsService = new KeywordsExtractionService();

        // 构造分块服务并初始化 ONNX
        service = new ContentSplitterService(config, keywordsService);
        service.init();
    }

    private static final String SAMPLE_TEXT = """
              世界青年共话人工智能与青年赋能
              2026年06月17日08:40 | 来源：新华社收藏
              新华社武汉6月16日电（记者宋立崑、方亚东）作为2026年世界青年发展论坛的主题活动之一，“人工智能与青年赋能”主题论坛16日在湖北武汉举行。来自世界各地的百余名青年代表，围绕人工智能时代的价值引领、国际合作、青年责任等话题展开研讨。他们认为，当前和未来，世界青年需要以共同价值引领科技航向，以国际合作迎接时代变革。
            “我在湖北人形机器人创新中心看到了很多可爱的机器人，它们已经能唱歌、跳舞并做一些简单的工作了。”来自英国的高校学生菲利普·弗朗西斯·英格利希说，我相信随着人类更频繁地使用机器人，让机器人在更多现实场景下训练，它们会变得越来越聪明灵活，未来替代人类做更多重体力、重复性工作。
            与会青年代表认为，人类正处在一个由数据驱动、由智能引领的全新时代。人工智能是新一轮科技革命和产业变革的重要驱动力量，它能降低知识获取门槛，重构创新创业逻辑，为青年施展才华提供更广阔的舞台。
            “人工智能已然成为现实，正在从根本上重塑我们的生产、生活方式。”东风汽车集团有限公司副总经理尤峥在嘉宾致辞中表示，产业界正在见证人工智能技术全面落地应用的历史进程，青年人拥有新锐的视角、无限的创意和对前沿科技的敏锐直觉，已经成为这一新技术的发展定义者、应用主导者和价值创造者。
            “我们也必须清醒地认识到相关风险，技术并非天生向善，人工智能可能会加剧不平等的状况。”国际劳工组织中国和蒙古局副局长戴晓初表示，科技创新必须始终与优质的生活质量、公平的工资待遇、健全的社会保障等基本权利相结合。“青年人需要处于技术的中心位置，深度参与人工智能的设计与治理，确保技术始终服务于人。”
            
              (责编：王禹蘅、刘洁妍)
            """;

    @Test
    @DisplayName("语义分块 — 时政文本应正确切分为多个 chunk")
    void shouldSplitPoliticalTextIntoChunks() {
        Document doc = new Document(SAMPLE_TEXT);
        List<Document> chunks = service.apply(List.of(doc));

        assertThat(chunks).isNotNull().isNotEmpty();

        System.out.println("=".repeat(60));
        System.out.println("输入文本: " + SAMPLE_TEXT.length() + " 字符");
        System.out.println("输出 chunk 数: " + chunks.size());
        System.out.println("=".repeat(60));

        for (int i = 0; i < chunks.size(); i++) {
            Document chunk = chunks.get(i);
            System.out.println("\n--- Chunk " + i + " ---");
            System.out.println("句子数: " + chunk.getMetadata().get("chunk_sentence_count"));
            System.out.println("字符数: " + chunk.getMetadata().get("chunk_char_count"));
            System.out.println("关键词: " + chunk.getMetadata().get("keywords"));
            System.out.println("内容: " + chunk.getText());
        }

        // 验证每个 chunk 都有必要的元数据
        for (Document chunk : chunks) {
            assertThat(chunk.getMetadata()).containsKeys(
                    "chunk_index",
                    "chunk_sentence_count",
                    "chunk_char_count"
            );
        }

        System.out.println("\n" + "=".repeat(60));
        System.out.println("✅ 测试通过");
    }

    @Test
    @DisplayName("空文本 — 返回空列表")
    void shouldReturnEmptyListForBlankText() {
        Document doc = new Document("");
        List<Document> chunks = service.apply(List.of(doc));
        assertThat(chunks).isEmpty();
    }

    @Test
    @DisplayName("单句 — 返回单个 chunk")
    void shouldReturnSingleChunkForOneSentence() {
        Document doc = new Document("这是一句单独的时政新闻。");
        List<Document> chunks = service.apply(List.of(doc));
        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).getMetadata().get("chunk_sentence_count")).isEqualTo("1");
    }
}

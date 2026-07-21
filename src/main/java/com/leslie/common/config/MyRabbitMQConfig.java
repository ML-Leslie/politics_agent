package com.leslie.common.config;

import com.leslie.common.constant.RabbitMQConstants;
import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MyRabbitMQConfig {

    /**
     * JSON 转换
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new JacksonJsonMessageConverter();
    }

    /**
     * 声明交换机 (Direct 类型)
     */
    @Bean
    public DirectExchange newsExchange() {
        // durable: true (消息持久化)
        return new DirectExchange(RabbitMQConstants.NEWS_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange ragExchange() {
        // durable: true (消息持久化)
        return new DirectExchange(RabbitMQConstants.RAG_EXCHANGE, true, false);
    }

    /**
     * 声明队列
     */
    @Bean
    public Queue newsQueue() {
        // durable: true (队列持久化)
        return new Queue(RabbitMQConstants.NEWS_ANALYZE_QUEUE, true);
    }

    @Bean
    public Queue ragQueue() {
        // durable: true (队列持久化)
        return new Queue(RabbitMQConstants.RAG_ANALYZE_QUEUE, true);
    }

    @Bean
    public Binding ragBinding(Queue ragQueue, DirectExchange ragExchange) {
        return BindingBuilder.bind(ragQueue).to(ragExchange).with(RabbitMQConstants.RAG_ROUTING_KEY);
    }

    /**
     * 声明绑定关系：将队列绑定到交换机，并指定路由键
     */
    @Bean
    public Binding newsBinding(Queue newsQueue, DirectExchange newsExchange) {
        return BindingBuilder.bind(newsQueue).to(newsExchange).with(RabbitMQConstants.NEWS_ROUTING_KEY);
    }

    // ======= 长期记忆压缩 ========

    @Bean
    public DirectExchange memoryCompressExchange() {
        return new DirectExchange(RabbitMQConstants.MEMORY_COMPRESS_EXCHANGE, true, false);
    }

    @Bean
    public Queue memoryCompressQueue() {
        return new Queue(RabbitMQConstants.MEMORY_COMPRESS_QUEUE, true);
    }

    @Bean
    public Binding memoryCompressBinding(Queue memoryCompressQueue, DirectExchange memoryCompressExchange) {
        return BindingBuilder.bind(memoryCompressQueue)
                .to(memoryCompressExchange)
                .with(RabbitMQConstants.MEMORY_COMPRESS_ROUTING_KEY);
    }

}

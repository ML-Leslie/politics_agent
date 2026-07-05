package com.leslie.common.config;

import com.baomidou.mybatisplus.extension.handlers.AbstractJsonTypeHandler;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;
import org.postgresql.util.PGobject;

import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * PostgreSQL JSONB 自定义类型处理器。
 * <p>
 * 解决 MyBatis-Plus 内置 JacksonTypeHandler/Jackson3TypeHandler 写入 JSONB 列时
 * JDBC 将值当作 character varying 发送，导致 PostgreSQL 报
 * "column is of type jsonb but expression is of type character varying" 的问题。
 * </p>
 * <p>
 * 核心差异：通过 {@link PGobject} 显式指定类型为 <strong>jsonb</strong>，
 * 而非调用 {@code ps.setString()}。
 * </p>
 */
@MappedTypes({Object.class})
public class JsonbTypeHandler extends AbstractJsonTypeHandler<Object> {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    public JsonbTypeHandler(Class<?> type) {
        super(type);
    }

    /**
     * 写入 JSONB 列 —— 使用 PGobject 包装，确保 PostgreSQL 端识别为 jsonb 类型
     */
    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Object parameter, JdbcType jdbcType)
            throws SQLException {
        PGobject pgObject = new PGobject();
        pgObject.setType("jsonb");
        pgObject.setValue(toJson(parameter));
        ps.setObject(i, pgObject);
    }

    /**
     * JSON 反序列化 → Java 对象
     */
    @Override
    public Object parse(String json) {
        try {
            return OBJECT_MAPPER.readValue(json, OBJECT_MAPPER.constructType(getFieldType()));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSONB 反序列化失败: " + json, e);
        }
    }

    /**
     * Java 对象 → JSON 字符串
     */
    @Override
    public String toJson(Object obj) {
        try {
            return OBJECT_MAPPER.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("JSONB 序列化失败", e);
        }
    }
}

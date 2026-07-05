package com.leslie.common.config;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
public class MyMetaObjectHandler implements MetaObjectHandler {
    @Override
    public void insertFill(MetaObject metaObject) {
        LocalDateTime now = LocalDateTime.now();

        strictInsertFill(metaObject, "uploadedAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "lastAccessedAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "createdAt", LocalDateTime.class, now);
        strictInsertFill(metaObject, "updatedAt", LocalDateTime.class, now);

        // 如果实体里没手动赋值，这里默认给 1
        Object accessCount = getFieldValByName("accessCount", metaObject);
        if (accessCount == null) {
            strictInsertFill(metaObject, "accessCount", Integer.class, 1);
        }
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        strictUpdateFill(metaObject, "lastAccessedAt", LocalDateTime.class, LocalDateTime.now());
        strictUpdateFill(metaObject, "updatedAt", LocalDateTime.class, LocalDateTime.now());
    }
}

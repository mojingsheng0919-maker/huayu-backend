package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ContentIdempotencyMapper extends BaseMapper<ContentIdempotencyEntity> {

    @Select(
            """
            SELECT * FROM content_idempotency
            WHERE actor_id = #{actorId} AND operation = #{operation} AND idem_key = #{idemKey}
            FOR UPDATE
            """)
    ContentIdempotencyEntity lock(
            @Param("actorId") String actorId,
            @Param("operation") String operation,
            @Param("idemKey") String idemKey);

    @Delete(
            """
            DELETE FROM content_idempotency
            WHERE actor_id = #{actorId} AND operation = #{operation} AND idem_key = #{idemKey}
            """)
    int delete(
            @Param("actorId") String actorId,
            @Param("operation") String operation,
            @Param("idemKey") String idemKey);
}


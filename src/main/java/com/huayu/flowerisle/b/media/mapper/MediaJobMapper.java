package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MediaJobMapper extends BaseMapper<MediaJobEntity> {

    @Select("SELECT * FROM media_job WHERE dedup_key = #{dedupKey}")
    MediaJobEntity findByDedupKey(@Param("dedupKey") String dedupKey);

    @Select(
            """
            SELECT * FROM media_job
            WHERE (state = 'PENDING' AND next_attempt_at <= #{now})
               OR (state = 'RUNNING' AND lease_until IS NOT NULL AND lease_until < #{now})
            ORDER BY next_attempt_at ASC, id ASC
            LIMIT #{limit}
            """)
    List<MediaJobEntity> findClaimable(
            @Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update(
            """
            UPDATE media_job
            SET state = 'RUNNING', attempts = attempts + 1, lease_until = #{leaseUntil},
                updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND version = #{version}
              AND ((state = 'PENDING' AND next_attempt_at <= #{now})
                OR (state = 'RUNNING' AND lease_until IS NOT NULL AND lease_until < #{now}))
            """)
    int claim(
            @Param("id") String id,
            @Param("version") long version,
            @Param("now") LocalDateTime now,
            @Param("leaseUntil") LocalDateTime leaseUntil);

    @Update(
            """
            UPDATE media_job
            SET state = 'SUCCEEDED', lease_until = NULL, last_error = NULL,
                updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND state = 'RUNNING'
            """)
    int succeed(@Param("id") String id, @Param("now") LocalDateTime now);

    @Update(
            """
            UPDATE media_job
            SET state = 'PENDING', next_attempt_at = #{nextAttemptAt}, lease_until = NULL,
                last_error = #{error}, updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND state = 'RUNNING'
            """)
    int retry(
            @Param("id") String id,
            @Param("nextAttemptAt") LocalDateTime nextAttemptAt,
            @Param("error") String error,
            @Param("now") LocalDateTime now);

    @Update(
            """
            UPDATE media_job
            SET state = 'DEAD', lease_until = NULL, last_error = #{error},
                updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND state = 'RUNNING'
            """)
    int dead(
            @Param("id") String id,
            @Param("error") String error,
            @Param("now") LocalDateTime now);
}

package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MediaAssetMapper extends BaseMapper<MediaAssetEntity> {

    @Select("SELECT * FROM media_asset WHERE id = #{id} FOR UPDATE")
    MediaAssetEntity lockById(@Param("id") String id);

    @Select(
            """
            SELECT DISTINCT a.* FROM media_asset a
            JOIN asset_binding b ON b.asset_id = a.id
            WHERE b.target_type = #{targetType} AND b.target_id = #{targetId}
              AND a.public_key IS NOT NULL
              AND NOT EXISTS (
                SELECT 1 FROM asset_binding live
                WHERE live.asset_id = a.id AND live.active_public = 1
              )
            """)
    List<MediaAssetEntity> findOrphansAfterTargetHidden(
            @Param("targetType") String targetType, @Param("targetId") String targetId);

    @Select(
            """
            SELECT a.* FROM media_asset a
            WHERE a.state = 'UPLOAD_PENDING' AND a.updated_at < #{cutoff}
              AND NOT EXISTS (SELECT 1 FROM asset_binding b WHERE b.asset_id = a.id)
            ORDER BY a.updated_at ASC, a.id ASC
            LIMIT #{limit}
            """)
    List<MediaAssetEntity> findStaleUnbound(
            @Param("cutoff") LocalDateTime cutoff, @Param("limit") int limit);

    @Update(
            """
            UPDATE media_asset
            SET public_key = NULL, updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND public_key = #{oldKey}
            """)
    int clearPublicKey(
            @Param("id") String id,
            @Param("oldKey") String oldKey,
            @Param("now") LocalDateTime now);

    @Update(
            """
            UPDATE media_asset
            SET public_key = #{publicKey}, released_at = #{now}, updated_at = #{now}, version = version + 1
            WHERE id = #{id} AND state = 'READY'
            """)
    int setPublicKey(
            @Param("id") String id,
            @Param("publicKey") String publicKey,
            @Param("now") LocalDateTime now);
}

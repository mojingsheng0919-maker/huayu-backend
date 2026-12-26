package com.huayu.flowerisle.b.media.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface AssetBindingMapper extends BaseMapper<AssetBindingEntity> {

    @Select(
            """
            SELECT * FROM asset_binding
            WHERE target_type = #{targetType} AND target_id = #{targetId}
              AND target_version = #{targetVersion}
            ORDER BY asset_id ASC
            FOR UPDATE
            """)
    List<AssetBindingEntity> lockByTargetVersion(
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("targetVersion") long targetVersion);

    @Select(
            """
            SELECT * FROM asset_binding
            WHERE target_type = #{targetType} AND target_id = #{targetId}
              AND target_version = #{targetVersion}
            ORDER BY asset_id ASC
            """)
    List<AssetBindingEntity> findByTargetVersion(
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("targetVersion") long targetVersion);

    @Select(
            """
            SELECT * FROM asset_binding
            WHERE target_type = #{targetType} AND target_id = #{targetId} AND active_public = 1
            ORDER BY target_version DESC
            FOR UPDATE
            """)
    List<AssetBindingEntity> lockActiveForTarget(
            @Param("targetType") String targetType, @Param("targetId") String targetId);

    @Select(
            """
            SELECT COUNT(*) FROM asset_binding
            WHERE asset_id = #{assetId}
            """)
    long countByAsset(@Param("assetId") String assetId);

    @Select(
            """
            SELECT COUNT(*) FROM asset_binding
            WHERE asset_id = #{assetId} AND active_public = 1
            """)
    long countActivePublicByAsset(@Param("assetId") String assetId);

    @Update(
            """
            UPDATE asset_binding
            SET active_public = 0, updated_at = #{now}, version = version + 1
            WHERE target_type = #{targetType} AND target_id = #{targetId} AND active_public = 1
            """)
    int deactivateTarget(
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("now") LocalDateTime now);

    @Update(
            """
            UPDATE asset_binding
            SET active_public = 1, released_at = #{now}, updated_at = #{now}, version = version + 1
            WHERE asset_id = #{assetId} AND target_type = #{targetType}
              AND target_id = #{targetId} AND target_version = #{targetVersion}
            """)
    int activate(
            @Param("assetId") String assetId,
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("targetVersion") long targetVersion,
            @Param("now") LocalDateTime now);
}

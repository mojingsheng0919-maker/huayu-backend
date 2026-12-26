package com.huayu.flowerisle.b.tutorial.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface TutorialMapper extends BaseMapper<TutorialEntity> {

    @Select("SELECT * FROM tutorial WHERE id = #{id} FOR UPDATE")
    TutorialEntity lockById(@Param("id") String id);

    @Select(
            """
            <script>
            SELECT * FROM tutorial
            <where>
              <if test="status != null"> AND status = #{status} </if>
              <if test="speciesId != null"> AND species_id = #{speciesId} </if>
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(draft_json, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="pattern != null"> AND title LIKE #{pattern} </if>
            </where>
            ORDER BY updated_at DESC, id ASC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<TutorialEntity> findAdminPage(
            @Param("status") String status,
            @Param("speciesId") String speciesId,
            @Param("difficulty") Integer difficulty,
            @Param("pattern") String pattern,
            @Param("limit") int limit,
            @Param("offset") long offset);

    @Select(
            """
            <script>
            SELECT COUNT(*) FROM tutorial
            <where>
              <if test="status != null"> AND status = #{status} </if>
              <if test="speciesId != null"> AND species_id = #{speciesId} </if>
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(draft_json, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="pattern != null"> AND title LIKE #{pattern} </if>
            </where>
            </script>
            """)
    long countAdmin(
            @Param("status") String status,
            @Param("speciesId") String speciesId,
            @Param("difficulty") Integer difficulty,
            @Param("pattern") String pattern);

    @Select(
            """
            <script>
            SELECT t.* FROM tutorial t
            WHERE t.status = 'PUBLISHED' AND t.published_snapshot IS NOT NULL
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(t.published_snapshot, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="maxMinutes != null"> AND CAST(JSON_EXTRACT(t.published_snapshot, '$.minutes') AS UNSIGNED) &lt;= #{maxMinutes} </if>
              <if test="speciesId != null"> AND t.species_id = #{speciesId} </if>
              <if test="pattern != null">
                AND (t.title LIKE #{pattern}
                     OR EXISTS (SELECT 1 FROM material m WHERE m.tutorial_id = t.id AND m.name LIKE #{pattern}))
              </if>
              <if test="materialPattern != null">
                AND EXISTS (SELECT 1 FROM material m2 WHERE m2.tutorial_id = t.id AND m2.name LIKE #{materialPattern})
              </if>
            ORDER BY t.published_at DESC, t.id ASC
            <if test="limit != null"> LIMIT #{limit} OFFSET #{offset} </if>
            </script>
            """)
    List<TutorialEntity> findPublic(
            @Param("pattern") String pattern,
            @Param("materialPattern") String materialPattern,
            @Param("difficulty") Integer difficulty,
            @Param("maxMinutes") Integer maxMinutes,
            @Param("speciesId") String speciesId,
            @Param("limit") Integer limit,
            @Param("offset") long offset);

    @Select(
            """
            <script>
            SELECT COUNT(*) FROM tutorial t
            WHERE t.status = 'PUBLISHED' AND t.published_snapshot IS NOT NULL
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(t.published_snapshot, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="maxMinutes != null"> AND CAST(JSON_EXTRACT(t.published_snapshot, '$.minutes') AS UNSIGNED) &lt;= #{maxMinutes} </if>
              <if test="speciesId != null"> AND t.species_id = #{speciesId} </if>
              <if test="pattern != null">
                AND (t.title LIKE #{pattern}
                     OR EXISTS (SELECT 1 FROM material m WHERE m.tutorial_id = t.id AND m.name LIKE #{pattern}))
              </if>
              <if test="materialPattern != null">
                AND EXISTS (SELECT 1 FROM material m2 WHERE m2.tutorial_id = t.id AND m2.name LIKE #{materialPattern})
              </if>
            </script>
            """)
    long countPublic(
            @Param("pattern") String pattern,
            @Param("materialPattern") String materialPattern,
            @Param("difficulty") Integer difficulty,
            @Param("maxMinutes") Integer maxMinutes,
            @Param("speciesId") String speciesId);

    @Select(
            """
            SELECT * FROM tutorial
            WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL
            ORDER BY published_at DESC, id ASC
            LIMIT #{limit}
            """)
    List<TutorialEntity> findFeatured(@Param("limit") int limit);

    @Select(
            """
            SELECT * FROM tutorial
            WHERE species_id = #{speciesId} AND status = 'PUBLISHED' AND published_snapshot IS NOT NULL
            ORDER BY published_at DESC, id ASC
            LIMIT #{limit}
            """)
    List<TutorialEntity> findPublishedBySpecies(
            @Param("speciesId") String speciesId, @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM tutorial WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL")
    long countPublished();

    @Select(
            """
            SELECT * FROM tutorial
            WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL AND title LIKE #{pattern}
            """)
    List<TutorialEntity> searchPublished(@Param("pattern") String pattern);

    @Select(
            """
            SELECT COUNT(*) FROM tutorial
            WHERE id = #{id} AND status = 'PUBLISHED' AND published_version = #{version}
            """)
    long countPublicAtVersion(@Param("id") String id, @Param("version") long version);
}


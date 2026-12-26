package com.huayu.flowerisle.b.species.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SpeciesMapper extends BaseMapper<SpeciesEntity> {

    @Select("SELECT * FROM species WHERE id = #{id} FOR UPDATE")
    SpeciesEntity lockById(@Param("id") String id);

    @Select("SELECT * FROM species WHERE slug = #{slug}")
    SpeciesEntity findBySlug(@Param("slug") String slug);

    @Select(
            """
            <script>
            SELECT * FROM species
            <where>
              <if test="status != null"> AND status = #{status} </if>
              <if test="family != null"> AND JSON_UNQUOTE(JSON_EXTRACT(draft_json, '$.family')) = #{family} </if>
              <if test="pattern != null">
                AND (name LIKE #{pattern} OR slug LIKE #{pattern}
                     OR COALESCE(JSON_UNQUOTE(JSON_EXTRACT(draft_json, '$.scientificName')), '') LIKE #{pattern})
              </if>
            </where>
            ORDER BY updated_at DESC, id ASC
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<SpeciesEntity> findAdminPage(
            @Param("status") String status,
            @Param("family") String family,
            @Param("pattern") String pattern,
            @Param("limit") int limit,
            @Param("offset") long offset);

    @Select(
            """
            <script>
            SELECT COUNT(*) FROM species
            <where>
              <if test="status != null"> AND status = #{status} </if>
              <if test="family != null"> AND JSON_UNQUOTE(JSON_EXTRACT(draft_json, '$.family')) = #{family} </if>
              <if test="pattern != null">
                AND (name LIKE #{pattern} OR slug LIKE #{pattern}
                     OR COALESCE(JSON_UNQUOTE(JSON_EXTRACT(draft_json, '$.scientificName')), '') LIKE #{pattern})
              </if>
            </where>
            </script>
            """)
    long countAdmin(
            @Param("status") String status,
            @Param("family") String family,
            @Param("pattern") String pattern);

    @Select(
            """
            <script>
            SELECT s.* FROM species s
            WHERE s.status = 'PUBLISHED' AND s.published_snapshot IS NOT NULL
              <if test="season != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.season')) = #{season} </if>
              <if test="family != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.family')) = #{family} </if>
              <if test="genus != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.genus')) = #{genus} </if>
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(s.published_snapshot, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="light != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.light')) = #{light} </if>
              <if test="petSafety != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.petSafety')) = #{petSafety} </if>
              <if test="pattern != null">
                AND (JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.name')) LIKE #{pattern}
                     OR s.slug LIKE #{pattern}
                     OR EXISTS (SELECT 1 FROM species_alias sa WHERE sa.species_id = s.id AND sa.normalized_name LIKE #{pattern}))
              </if>
            ORDER BY s.published_at DESC, s.id ASC
            <if test="limit != null"> LIMIT #{limit} OFFSET #{offset} </if>
            </script>
            """)
    List<SpeciesEntity> findPublic(
            @Param("pattern") String pattern,
            @Param("season") String season,
            @Param("family") String family,
            @Param("genus") String genus,
            @Param("difficulty") Integer difficulty,
            @Param("light") String light,
            @Param("petSafety") String petSafety,
            @Param("limit") Integer limit,
            @Param("offset") long offset);

    @Select(
            """
            <script>
            SELECT COUNT(*) FROM species s
            WHERE s.status = 'PUBLISHED' AND s.published_snapshot IS NOT NULL
              <if test="season != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.season')) = #{season} </if>
              <if test="family != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.family')) = #{family} </if>
              <if test="genus != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.genus')) = #{genus} </if>
              <if test="difficulty != null"> AND CAST(JSON_EXTRACT(s.published_snapshot, '$.difficulty') AS UNSIGNED) = #{difficulty} </if>
              <if test="light != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.light')) = #{light} </if>
              <if test="petSafety != null"> AND JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.petSafety')) = #{petSafety} </if>
              <if test="pattern != null">
                AND (JSON_UNQUOTE(JSON_EXTRACT(s.published_snapshot, '$.name')) LIKE #{pattern}
                     OR s.slug LIKE #{pattern}
                     OR EXISTS (SELECT 1 FROM species_alias sa WHERE sa.species_id = s.id AND sa.normalized_name LIKE #{pattern}))
              </if>
            </script>
            """)
    long countPublic(
            @Param("pattern") String pattern,
            @Param("season") String season,
            @Param("family") String family,
            @Param("genus") String genus,
            @Param("difficulty") Integer difficulty,
            @Param("light") String light,
            @Param("petSafety") String petSafety);

    @Select(
            """
            SELECT * FROM species
            WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL
            ORDER BY COALESCE(CAST(JSON_EXTRACT(published_snapshot, '$.weight') AS UNSIGNED), 0) DESC,
                     published_at DESC, id ASC
            LIMIT #{limit}
            """)
    List<SpeciesEntity> findFeatured(@Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM species WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL")
    long countPublished();

    @Select(
            """
            SELECT * FROM species
            WHERE status = 'PUBLISHED' AND published_snapshot IS NOT NULL
              AND (JSON_UNQUOTE(JSON_EXTRACT(published_snapshot, '$.name')) LIKE #{pattern}
                   OR EXISTS (SELECT 1 FROM species_alias sa WHERE sa.species_id = species.id
                              AND sa.normalized_name LIKE #{pattern}))
            """)
    List<SpeciesEntity> searchPublished(@Param("pattern") String pattern);

    @Select(
            """
            SELECT COUNT(*) FROM species
            WHERE id = #{id} AND status = 'PUBLISHED' AND published_version = #{version}
            """)
    long countPublicAtVersion(@Param("id") String id, @Param("version") long version);
}


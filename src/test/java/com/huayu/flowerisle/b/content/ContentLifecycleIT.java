package com.huayu.flowerisle.b.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.huayu.flowerisle.b.media.application.MediaJobRunner;
import com.huayu.flowerisle.b.support.AbstractBackendIT;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ContentLifecycleIT extends AbstractBackendIT {

    @Autowired ObjectMapper mapper;
    @Autowired MediaJobRunner jobRunner;

    @Test
    void failedCreateRollsBackBindingAndIdempotencyThenSameKeyCanRetry() throws Exception {
        String mediaId = uploadAsEditor("editor1", "SPECIES");
        Map<String, Object> invalid = speciesForm("回滚花种", "rollback-flower", mediaId);
        invalid.put("mediaIds", List.of(mediaId, "md_missing"));
        String key = "species-rollback-0001";
        mvc.perform(
                        adminPost("/api/v1/admin/species", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(invalid)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM species", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM species_image", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM asset_binding", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM content_idempotency", Integer.class))
                .isZero();

        Map<String, Object> valid = speciesForm("回滚花种", "rollback-flower", mediaId);
        MvcResult retried =
                mvc.perform(
                                adminPost("/api/v1/admin/species", key)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsString(valid)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.version").value(1))
                        .andReturn();
        String createdId =
                mapper.readTree(retried.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("id")
                        .asText();
        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(
                                                                Map.of(
                                                                        "id", createdId, "version",
                                                                        1)),
                                                        "action",
                                                        "TAKEDOWN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(false))
                .andExpect(jsonPath("$.data.items[0].code").value("STATE_CONFLICT"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM species WHERE id = ?", String.class, createdId))
                .isEqualTo("DRAFT");

        mvc.perform(
                        adminPost("/api/v1/admin/species", "species-rollback-0002")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(valid)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM species", Integer.class)).isEqualTo(1);
    }

    @Test
    void speciesDraftPublishEditTakedownAndRepublishMatchContract() throws Exception {
        when(workQuery.publicBySpecies(anyString(), anyInt())).thenReturn(List.of());
        when(workQuery.publicByTemplate(anyString(), anyInt())).thenReturn(List.of());
        String mediaId = uploadAsEditor("editor1", "SPECIES");
        Map<String, Object> form = speciesForm("鸢尾", "iris", mediaId);

        String key = "species-create-0001";
        MvcResult createdResult =
                mvc.perform(
                                adminPost("/api/v1/admin/species", key)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsString(form)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.code").value("OK"))
                        .andExpect(jsonPath("$.data.version").value(1))
                        .andExpect(header().string("Cache-Control", "private, no-store"))
                        .andReturn();
        String id =
                mapper.readTree(
                                createdResult
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("id")
                        .asText();
        assertThat(id).startsWith("sp_");

        mvc.perform(
                        adminPost("/api/v1/admin/species", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(form)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(id));
        Map<String, Object> changed = speciesForm("另一个标题", "iris-other", mediaId);
        mvc.perform(
                        adminPost("/api/v1/admin/species", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(mapper.writeValueAsString(changed)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM species", Integer.class)).isEqualTo(1);

        mvc.perform(get("/api/v1/admin/species/" + id).with(user("editor1").roles("EDITOR")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.data.form.sourceRef").value("LIC-IRIS-001"))
                .andExpect(
                        jsonPath("$.data.form.body")
                                .value(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.containsString("script"))))
                .andExpect(jsonPath("$.data.images[0].url").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("DRAFT"));

        mvc.perform(get("/api/v1/species/iris"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/v1/admin/species").with(user("plain").roles("USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/admin/species"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));

        MvcResult publish =
                mvc.perform(
                                adminPost("/api/v1/admin/species/status", null)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                mapper.writeValueAsString(
                                                        Map.of(
                                                                "items",
                                                                List.of(
                                                                        Map.of(
                                                                                "id", id, "version",
                                                                                1)),
                                                                "action",
                                                                "PUBLISH"))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.items[0].ok").value(true))
                        .andExpect(jsonPath("$.data.items[0].code").value("OK"))
                        .andExpect(jsonPath("$.data.items[0].version").value(1))
                        .andReturn();
        assertThat(publish.getResponse().getStatus()).isEqualTo(200);
        jobRunner.runOnce();

        mvc.perform(get("/api/v1/species/iris"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.flower.name").value("鸢尾"))
                .andExpect(jsonPath("$.data.flower.sourceRef").doesNotExist())
                .andExpect(
                        jsonPath("$.data.flower.body")
                                .value(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.containsString("script"))))
                .andExpect(jsonPath("$.data.gallery[0].mediaId").value(mediaId))
                .andExpect(jsonPath("$.data.version").value(1));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM species_alias WHERE species_id = ? AND"
                                        + " normalized_name = '蓝蝴蝶'",
                                Integer.class,
                                id))
                .isEqualTo(1);

        when(interactionMetrics.favoriteCounts(eq("SPECIES"), anyCollection()))
                .thenReturn(Map.of(id, 4L));
        when(workQuery.publicWorkCountsBySpecies(anyCollection())).thenReturn(Map.of(id, 2L));
        mvc.perform(get("/api/v1/species").param("q", "蓝蝴蝶").param("sort", "HOT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.items[0].cover.url").isNotEmpty());

        Map<String, Object> renamed = speciesForm("鸢尾新", "iris", mediaId);
        mvc.perform(
                        adminPut("/api/v1/admin/species/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("version", 1, "form", renamed))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2));
        mvc.perform(get("/api/v1/species/iris"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.flower.name").value("鸢尾"));

        Map<String, Object> movedSlug = speciesForm("鸢尾新", "iris-moved", mediaId);
        mvc.perform(
                        adminPut("/api/v1/admin/species/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("version", 2, "form", movedSlug))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_CONFLICT"));

        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 1)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(false))
                .andExpect(jsonPath("$.data.items[0].code").value("VERSION_CONFLICT"));
        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 2)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        jobRunner.runOnce();
        mvc.perform(get("/api/v1/species/iris"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.flower.name").value("鸢尾新"));

        String publicKey =
                jdbc.queryForObject(
                        "SELECT public_key FROM media_asset WHERE id = ?", String.class, mediaId);
        assertThat(publicKey).isNotBlank();
        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 2)),
                                                        "action",
                                                        "TAKEDOWN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        mvc.perform(get("/api/v1/species/iris")).andExpect(status().isNotFound());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT public_key FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isNull();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM species_alias WHERE species_id = ?",
                                Integer.class,
                                id))
                .isZero();
        jobRunner.runOnce();

        // 同一版本被重新发布时，必须重新产生衍生图并恢复公共地址。
        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 2)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        jobRunner.runOnce();
        mvc.perform(get("/api/v1/species/iris"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gallery[0].mediaId").value(mediaId));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT public_key FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isNotBlank();
    }

    @Test
    void tutorialKeepsOldSnapshotOnEditAndPublishesReorderedStepsAtomically() throws Exception {
        when(workQuery.publicByTemplate(anyString(), anyInt())).thenReturn(List.of());
        String speciesId = createPublishedSpecies("ys", "鸢尾");
        String mediaId = uploadAsEditor("editor1", "TEMPLATE");
        Map<String, Object> form = tutorialForm("纸艺鸢尾", speciesId, mediaId);

        String key = "tutorial-create-0001";
        MvcResult created =
                mvc.perform(
                                adminPost("/api/v1/admin/templates", key)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsString(form)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.data.version").value(1))
                        .andReturn();
        String id =
                mapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("id")
                        .asText();
        assertThat(id).startsWith("tp_");

        mvc.perform(get("/api/v1/admin/templates/" + id).with(user("editor2").roles("EDITOR")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(jsonPath("$.data.form.steps[0].stepId").value("s1"))
                .andExpect(jsonPath("$.data.form.sourceRef").value("LIC-TUTORIAL-001"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM material WHERE tutorial_id = ?",
                                Integer.class,
                                id))
                .isZero();

        when(interactionMetrics.favoriteCounts(eq("TEMPLATE"), anyCollection()))
                .thenReturn(Map.of(id, 7L));
        mvc.perform(
                        adminPost("/api/v1/admin/templates/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 1)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        jobRunner.runOnce();

        mvc.perform(get("/api/v1/templates/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tutorial.sourceRef").doesNotExist())
                .andExpect(jsonPath("$.data.tutorial.steps[0].stepId").value("s1"))
                .andExpect(jsonPath("$.data.tutorial.steps[1].stepId").value("s2"))
                .andExpect(jsonPath("$.data.tutorial.materials[0].name").value("皱纹纸"))
                .andExpect(jsonPath("$.data.favoriteCount").value(7))
                .andExpect(jsonPath("$.data.images[0].mediaId").value(mediaId));
        assertThat(
                        jdbc.queryForList(
                                "SELECT step_id FROM tutorial_step WHERE tutorial_id = ? ORDER BY"
                                        + " position",
                                String.class,
                                id))
                .containsExactly("s1", "s2");

        Map<String, Object> reordered = tutorialForm("纸艺鸢尾", speciesId, mediaId);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) reordered.get("steps");
        List<Map<String, Object>> swapped = new ArrayList<>();
        swapped.add(steps.get(0));
        swapped.add(steps.get(1));
        swapped.get(0).put("position", 20);
        swapped.get(0).put("mediaId", null);
        swapped.get(1).put("position", 10);
        swapped.get(1).put("mediaId", mediaId);
        reordered.put("steps", swapped);

        mvc.perform(
                        adminPut("/api/v1/admin/templates/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("version", 1, "form", reordered))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(2));
        // 保存新草稿不改变线上旧快照与公开有序表。
        mvc.perform(get("/api/v1/templates/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tutorial.steps[0].stepId").value("s1"));
        assertThat(
                        jdbc.queryForList(
                                "SELECT step_id FROM tutorial_step WHERE tutorial_id = ? ORDER BY"
                                        + " position",
                                String.class,
                                id))
                .containsExactly("s1", "s2");

        mvc.perform(get("/api/v1/templates").param("material", "皱纹纸"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
        mvc.perform(
                        adminPost("/api/v1/admin/templates/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 1)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].code").value("VERSION_CONFLICT"));
        mvc.perform(
                        adminPost("/api/v1/admin/templates/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 2)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        jobRunner.runOnce();
        mvc.perform(get("/api/v1/templates/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tutorial.steps[0].stepId").value("s2"))
                .andExpect(jsonPath("$.data.tutorial.steps[1].stepId").value("s1"));

        // 合并搜索共享分页窗口：精确匹配的花种先于标题包含关键词的教程。
        mvc.perform(get("/api/v1/search").param("q", "鸢尾").param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.flowers.length()").value(1))
                .andExpect(jsonPath("$.data.tutorials.length()").value(0));
        mvc.perform(get("/api/v1/search").param("q", "鸢尾").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.flowers[0].slug").value("ys"))
                .andExpect(jsonPath("$.data.tutorials[0].id").value(id));

        mvc.perform(
                        adminPost("/api/v1/admin/templates/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 2)),
                                                        "action",
                                                        "TAKEDOWN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        mvc.perform(get("/api/v1/templates/" + id)).andExpect(status().isNotFound());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM material WHERE tutorial_id = ?",
                                Integer.class,
                                id))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM tutorial_step WHERE tutorial_id = ?",
                                Integer.class,
                                id))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT public_key FROM media_asset WHERE id = ?",
                                String.class,
                                mediaId))
                .isNull();
    }

    private String createPublishedSpecies(String slug, String name) throws Exception {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("name", name);
        form.put("slug", slug);
        form.put("difficulty", 1);
        form.put("petSafety", "UNKNOWN");
        MvcResult created =
                mvc.perform(
                                adminPost("/api/v1/admin/species", "species-" + slug + "-0001")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(mapper.writeValueAsString(form)))
                        .andExpect(status().isCreated())
                        .andReturn();
        String id =
                mapper.readTree(created.getResponse().getContentAsString(StandardCharsets.UTF_8))
                        .path("data")
                        .path("id")
                        .asText();
        mvc.perform(
                        adminPost("/api/v1/admin/species/status", null)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of(
                                                        "items",
                                                        List.of(Map.of("id", id, "version", 1)),
                                                        "action",
                                                        "PUBLISH"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].ok").value(true));
        jobRunner.runOnce();
        return id;
    }

    private Map<String, Object> speciesForm(String name, String slug, String mediaId) {
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("name", name);
        form.put("slug", slug);
        form.put("scientificName", "Iris tectorum");
        form.put("aliases", List.of("蓝蝴蝶"));
        form.put("family", "鸢尾科");
        form.put("genus", "鸢尾属");
        form.put("season", "春季");
        form.put("bloom", "4–5 月");
        form.put("meaning", "爱的使者");
        form.put("difficulty", 2);
        form.put("light", "明亮散射光");
        form.put("watering", "见干见湿");
        form.put("temperature", "15–25℃");
        form.put("toxicity", "误食可能不适");
        form.put("petSafety", "UNKNOWN");
        form.put("mediaIds", List.of(mediaId));
        form.put(
                "body",
                "<p>养护正文</p><script>alert('xss')</script><img src=\"https://example.test/a.jpg\""
                        + " onerror=\"alert(1)\">");
        form.put("weight", 10);
        form.put("seo", Map.of("title", "鸢尾养护", "description", "鸢尾养护与风险提示"));
        form.put("sourceRef", "LIC-IRIS-001");
        return form;
    }

    private Map<String, Object> tutorialForm(String title, String speciesId, String mediaId) {
        Map<String, Object> s2 = new LinkedHashMap<>();
        s2.put("stepId", "s2");
        s2.put("position", 20);
        s2.put("text", "折叠花瓣");
        s2.put("mediaId", mediaId);
        Map<String, Object> s1 = new LinkedHashMap<>();
        s1.put("stepId", "s1");
        s1.put("position", 10);
        s1.put("text", "裁剪纸张");
        Map<String, Object> materials = new LinkedHashMap<>();
        materials.put("name", "皱纹纸");
        materials.put("amount", "3 张");
        materials.put("note", "蓝色");
        materials.put("substitute", "薄页纸");
        Map<String, Object> form = new LinkedHashMap<>();
        form.put("title", title);
        form.put("speciesId", speciesId);
        form.put("coverId", mediaId);
        form.put("authorName", "花屿编辑");
        form.put("difficulty", 2);
        form.put("minutes", 30);
        form.put("materials", List.of(materials));
        form.put("tools", List.of("剪刀", "胶水"));
        form.put("steps", List.of(s2, s1));
        form.put("tips", "<p>慢慢来</p>");
        form.put("seo", Map.of("title", title, "description", "纸花教程"));
        form.put("sourceRef", "LIC-TUTORIAL-001");
        return form;
    }

    private String uploadAsEditor(String username, String purpose) throws Exception {
        byte[] png = pngBytes();
        String sha = sha256(png);
        MvcResult policyResult =
                mvc.perform(
                                post("/api/v1/media/upload-policy")
                                        .with(user(username).roles("USER", "EDITOR"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                mapper.writeValueAsString(
                                                        Map.of(
                                                                "purpose",
                                                                purpose,
                                                                "mime",
                                                                "image/png",
                                                                "bytes",
                                                                png.length,
                                                                "sha256",
                                                                sha))))
                        .andExpect(status().isCreated())
                        .andReturn();
        JsonNode policy =
                mapper.readTree(
                                policyResult
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .path("data");
        String mediaId = policy.path("mediaId").asText();
        HttpResponse<Void> uploaded =
                HttpClient.newHttpClient()
                        .send(
                                HttpRequest.newBuilder(
                                                URI.create(policy.path("uploadUrl").asText()))
                                        .header("Content-Type", "image/png")
                                        .PUT(HttpRequest.BodyPublishers.ofByteArray(png))
                                        .build(),
                                HttpResponse.BodyHandlers.discarding());
        assertThat(uploaded.statusCode()).isBetween(200, 299);
        mvc.perform(
                        post("/api/v1/media/confirm")
                                .with(user(username).roles("USER", "EDITOR"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        mapper.writeValueAsString(
                                                Map.of("mediaId", mediaId, "sha256", sha))))
                .andExpect(status().isOk());
        jobRunner.runOnce();
        return mediaId;
    }

    private MockHttpServletRequestBuilder adminPost(String path, String idempotencyKey) {
        MockHttpServletRequestBuilder builder =
                post(path).with(user("editor1").roles("USER", "EDITOR"));
        return idempotencyKey == null ? builder : builder.header("Idempotency-Key", idempotencyKey);
    }

    private MockHttpServletRequestBuilder adminPut(String path) {
        return put(path).with(user("editor1").roles("USER", "EDITOR"));
    }

    private static byte[] pngBytes() throws Exception {
        BufferedImage image = new BufferedImage(48, 32, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(new Color(90, 120, 190));
            graphics.fillRect(0, 0, 48, 32);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}

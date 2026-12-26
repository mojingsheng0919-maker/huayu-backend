package com.huayu.flowerisle.b.portal.api;

import com.huayu.flowerisle.b.portal.port.DashboardCaseView;
import com.huayu.flowerisle.b.portal.port.DashboardTaskView;
import com.huayu.flowerisle.b.species.api.SpeciesModels.FlowerCard;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import com.huayu.flowerisle.b.tutorial.api.TutorialModels.TutorialCard;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PortalModels {

    private PortalModels() {}

    public record User(String id, String nickname, String avatarUrl) {}

    public record WorkCard(
            String id,
            String title,
            User author,
            Pic cover,
            List<String> tags,
            long likeCount,
            long commentCount,
            Instant publishedAt) {}

    public record Stats(long species, long templates, long works) {}

    public record Home(
            String quote,
            List<FlowerCard> flowers,
            List<TutorialCard> tutorials,
            List<WorkCard> works,
            Stats counts) {}

    public record Results(
            List<FlowerCard> flowers,
            List<TutorialCard> tutorials,
            long page,
            int size,
            long total) {}

    public record Trend(
            LocalDate date, long registered, long submitted) {}

    public record Dashboard(
            Long uv,
            Long submitted,
            Long pending,
            Long openCases,
            List<Trend> trend,
            List<DashboardTaskView> tasks,
            List<DashboardCaseView> cases) {}
}


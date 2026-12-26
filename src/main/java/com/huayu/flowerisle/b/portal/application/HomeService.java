package com.huayu.flowerisle.b.portal.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TextRules;
import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.portal.api.PortalModels.Home;
import com.huayu.flowerisle.b.portal.api.PortalModels.Stats;
import com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard;
import com.huayu.flowerisle.b.portal.infra.PortalMetrics;
import com.huayu.flowerisle.b.portal.port.PublicWorkQueryPort;
import com.huayu.flowerisle.b.species.application.SpeciesService;
import com.huayu.flowerisle.b.tutorial.application.TutorialQueryService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class HomeService {

    private static final Logger log = LoggerFactory.getLogger(HomeService.class);

    private final SpeciesService speciesService;
    private final TutorialQueryService tutorialQueryService;
    private final PublicWorkQueryPort workQuery;
    private final PortalMetrics metrics;
    private final FlowerIsleProperties properties;

    public HomeService(
            SpeciesService speciesService,
            TutorialQueryService tutorialQueryService,
            PublicWorkQueryPort workQuery,
            PortalMetrics metrics,
            FlowerIsleProperties properties) {
        this.speciesService = speciesService;
        this.tutorialQueryService = tutorialQueryService;
        this.workQuery = workQuery;
        this.metrics = metrics;
        this.properties = properties;
    }

    public Home home() {
        FlowerIsleProperties.Catalog config = properties.getCatalog();
        Long worksCount;
        try {
            worksCount = workQuery.publicWorkCount();
            if (worksCount == null || worksCount < 0) {
                throw new IllegalStateException("work count unavailable");
            }
        } catch (RuntimeException ex) {
            metrics.degraded("home_work_count_unavailable");
            log.warn("home public work count unavailable");
            throw BizException.unavailable("公开作品统计暂不可用，请稍后重试");
        }
        List<WorkCard> works;
        try {
            List<WorkCard> fetched = workQuery.homeWorks(config.getHomeWorks());
            works = fetched == null ? List.of() : fetched;
        } catch (RuntimeException ex) {
            metrics.degraded("home_works_unavailable");
            log.warn("home works feed unavailable");
            works = List.of();
        }
        String quote = TextRules.trimToNull(config.getQuote());
        Stats counts =
                new Stats(
                        speciesService.countPublished(),
                        tutorialQueryService.countPublished(),
                        worksCount);
        return new Home(
                quote,
                speciesService.featured(config.getHomeFlowers()),
                tutorialQueryService.featured(config.getHomeTutorials()),
                works,
                counts);
    }
}


package com.huayu.flowerisle.b.portal.port;

import com.huayu.flowerisle.b.portal.api.PortalModels.WorkCard;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** C 的公开作品聚合端口。只允许返回已公开且可展示的数据。 */
public interface PublicWorkQueryPort {

    List<WorkCard> publicBySpecies(String speciesId, int limit);

    List<WorkCard> publicByTemplate(String templateId, int limit);

    /** 花种 HOT 排序的 publicWorkCount；无公开作品时返回 0。故障抛异常。 */
    Map<String, Long> publicWorkCountsBySpecies(Collection<String> speciesIds);

    /** 教程 HOT 排序的 publicWorkCount；无公开作品时返回 0。故障抛异常。 */
    Map<String, Long> publicWorkCountsByTemplate(Collection<String> templateIds);

    List<WorkCard> homeWorks(int limit);

    /** 首页 counts.works；真实公开可见总数。故障抛异常，不能用 0 顶替。 */
    Long publicWorkCount();
}


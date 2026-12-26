package com.huayu.flowerisle.b.portal.port;

public interface CatalogCacheInvalidator {

    void evictSpecies(String slug);

    void evictSpeciesById(String id);

    void evictTutorial(String id);
}

package com.huayu.flowerisle.b.media.port;

/** CDN 清理适配器。未配置 CDN 时只回收源站对象并在回执中标明 ORIGIN_ONLY。 */
public interface CdnPurgeClient {

    PurgeReceipt purge(String publicUrl);

    record PurgeReceipt(String mode, String reference, boolean purged) {}
}


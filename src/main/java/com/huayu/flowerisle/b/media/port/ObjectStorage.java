package com.huayu.flowerisle.b.media.port;

import java.time.Duration;
import java.util.Optional;

/** S3 兼容对象存储端口，生产实现走 S3 SDK，不抓取任何用户提供的 URL。 */
public interface ObjectStorage {

    PresignedRequest presignPut(String objectKey, String contentType, Duration ttl);

    String presignGet(String objectKey, Duration ttl);

    Optional<StoredObject> head(String objectKey);

    Optional<byte[]> getBytes(String objectKey);

    StoredObject putBytes(String objectKey, byte[] bytes, String contentType);

    StoredObject copy(String sourceKey, String destinationKey);

    void delete(String objectKey);

    record PresignedRequest(String url, long expiresInSeconds) {}

    record StoredObject(long contentLength, String contentType, String versionId, String eTag) {}
}


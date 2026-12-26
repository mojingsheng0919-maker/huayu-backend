package com.huayu.flowerisle.b.media.infra;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import com.huayu.flowerisle.b.media.port.ObjectStorage;
import com.huayu.flowerisle.b.media.port.ObjectStorageException;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.CopyObjectResponse;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Component
public class S3ObjectStorage implements ObjectStorage {

    private final S3Client client;
    private final S3Presigner presigner;
    private final String bucket;

    public S3ObjectStorage(
            S3Client client, S3Presigner presigner, FlowerIsleProperties properties) {
        this.client = client;
        this.presigner = presigner;
        this.bucket = properties.getStorage().getBucket();
    }

    @Override
    public PresignedRequest presignPut(String objectKey, String contentType, Duration ttl) {
        try {
            PutObjectRequest put =
                    PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(objectKey)
                            .contentType(contentType)
                            .build();
            PutObjectPresignRequest request =
                    PutObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .putObjectRequest(put)
                            .build();
            return new PresignedRequest(
                    presigner.presignPutObject(request).url().toString(), ttl.toSeconds());
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("presign upload failed", ex);
        }
    }

    @Override
    public String presignGet(String objectKey, Duration ttl) {
        try {
            GetObjectRequest get = GetObjectRequest.builder().bucket(bucket).key(objectKey).build();
            GetObjectPresignRequest request =
                    GetObjectPresignRequest.builder()
                            .signatureDuration(ttl)
                            .getObjectRequest(get)
                            .build();
            return presigner.presignGetObject(request).url().toString();
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("presign read failed", ex);
        }
    }

    @Override
    public Optional<StoredObject> head(String objectKey) {
        try {
            HeadObjectResponse response =
                    client.headObject(
                            HeadObjectRequest.builder().bucket(bucket).key(objectKey).build());
            return Optional.of(
                    new StoredObject(
                            response.contentLength() == null ? 0 : response.contentLength(),
                            response.contentType(),
                            response.versionId(),
                            response.eTag()));
        } catch (NoSuchKeyException ex) {
            return Optional.empty();
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return Optional.empty();
            }
            throw new ObjectStorageException("object head failed", ex);
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("object head failed", ex);
        }
    }

    @Override
    public Optional<byte[]> getBytes(String objectKey) {
        try {
            ResponseBytes<GetObjectResponse> bytes =
                    client.getObjectAsBytes(
                            GetObjectRequest.builder().bucket(bucket).key(objectKey).build());
            return Optional.of(bytes.asByteArray());
        } catch (NoSuchKeyException ex) {
            return Optional.empty();
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return Optional.empty();
            }
            throw new ObjectStorageException("object read failed", ex);
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("object read failed", ex);
        }
    }

    @Override
    public StoredObject putBytes(String objectKey, byte[] bytes, String contentType) {
        try {
            PutObjectResponse response =
                    client.putObject(
                            PutObjectRequest.builder()
                                    .bucket(bucket)
                                    .key(objectKey)
                                    .contentType(contentType)
                                    .build(),
                            RequestBody.fromBytes(bytes));
            return new StoredObject(
                    bytes.length, contentType, response.versionId(), response.eTag());
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("object write failed", ex);
        }
    }

    @Override
    public StoredObject copy(String sourceKey, String destinationKey) {
        try {
            CopyObjectResponse response =
                    client.copyObject(
                            CopyObjectRequest.builder()
                                    .sourceBucket(bucket)
                                    .sourceKey(sourceKey)
                                    .destinationBucket(bucket)
                                    .destinationKey(destinationKey)
                                    .build());
            long length = head(destinationKey).map(StoredObject::contentLength).orElse(0L);
            return new StoredObject(length, "application/octet-stream", response.versionId(), null);
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("object copy failed", ex);
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            client.deleteObject(
                    DeleteObjectRequest.builder().bucket(bucket).key(objectKey).build());
        } catch (RuntimeException ex) {
            throw new ObjectStorageException("object delete failed", ex);
        }
    }
}

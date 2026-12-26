package com.huayu.flowerisle.b.media.infra;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import java.net.URI;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Configuration
public class S3StorageConfiguration {

    @Bean
    public S3Client s3Client(FlowerIsleProperties properties) {
        FlowerIsleProperties.Storage storage = properties.getStorage();
        return S3Client.builder()
                .endpointOverride(URI.create(storage.getEndpoint()))
                .region(Region.of(storage.getRegion()))
                .credentialsProvider(credentials(storage))
                .serviceConfiguration(s3Configuration(storage))
                .build();
    }

    @Bean
    public S3Presigner s3Presigner(FlowerIsleProperties properties) {
        FlowerIsleProperties.Storage storage = properties.getStorage();
        return S3Presigner.builder()
                .endpointOverride(URI.create(storage.getEndpoint()))
                .region(Region.of(storage.getRegion()))
                .credentialsProvider(credentials(storage))
                .serviceConfiguration(s3Configuration(storage))
                .build();
    }

    private static StaticCredentialsProvider credentials(FlowerIsleProperties.Storage storage) {
        if (storage.getAccessKey().isBlank() || storage.getSecretKey().isBlank()) {
            throw new IllegalStateException(
                    "S3 access credentials are required via environment variables");
        }
        return StaticCredentialsProvider.create(
                AwsBasicCredentials.create(storage.getAccessKey(), storage.getSecretKey()));
    }

    private static S3Configuration s3Configuration(FlowerIsleProperties.Storage storage) {
        return S3Configuration.builder().pathStyleAccessEnabled(storage.isPathStyle()).build();
    }
}


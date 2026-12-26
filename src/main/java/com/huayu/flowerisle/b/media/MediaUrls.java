package com.huayu.flowerisle.b.media;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import org.springframework.stereotype.Component;

@Component
public class MediaUrls {

    private final FlowerIsleProperties properties;

    public MediaUrls(FlowerIsleProperties properties) {
        this.properties = properties;
    }

    public String publicUrl(String publicKey) {
        if (publicKey == null || publicKey.isBlank()) {
            return null;
        }
        String base = properties.getStorage().getPublicBaseUrl();
        if (base == null || base.isBlank()) {
            base =
                    stripTrailingSlash(properties.getStorage().getEndpoint())
                            + "/"
                            + properties.getStorage().getBucket();
        }
        return stripTrailingSlash(base) + "/" + publicKey;
    }

    private static String stripTrailingSlash(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }
}


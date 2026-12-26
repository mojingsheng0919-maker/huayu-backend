package com.huayu.flowerisle.b.media.infra;

import com.huayu.flowerisle.b.media.port.CdnPurgeClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/**
 * 本地/未接 CDN 环境的诚实回执：没有可清共享缓存，只表示源站对象删除流程已执行。 生产若启用 CDN，O 提供真实 CdnPurgeClient
 * Bean（例如 @Primary），不得把此回执当成边缘节点已清。
 */
@Component
public class OriginOnlyCdnPurgeClient implements CdnPurgeClient {

    @Override
    public PurgeReceipt purge(String publicUrl) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String ref =
                    "origin-only:"
                            + HexFormat.of()
                                    .formatHex(
                                            digest.digest(
                                                    publicUrl.getBytes(StandardCharsets.UTF_8)))
                                    .substring(0, 12);
            return new PurgeReceipt("ORIGIN_ONLY", ref, true);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}

package com.huayu.flowerisle.b.media.api;

import com.huayu.flowerisle.b.security.CurrentActor;
import java.util.List;

/** C/B 编辑服务在本地事务中调用的资产绑定 Facade。 */
public interface MediaBindingFacade {

    void bind(
            CurrentActor actor,
            List<String> assetIds,
            ContentKind kind,
            String targetId,
            long targetVersion);

    List<String> boundAssetIds(ContentKind kind, String targetId, long targetVersion);

    /** 发布前复核该版本绑定仍全部为本人、用途匹配的 READY 资产；不生成新的绑定。 */
    void requireReadyBindings(ContentKind kind, String targetId, long targetVersion);
}

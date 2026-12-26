package com.huayu.flowerisle.b.media.api;

import com.huayu.flowerisle.b.security.CurrentActor;
import com.huayu.flowerisle.b.species.api.SpeciesModels.Pic;
import java.util.Collection;
import java.util.Map;

public interface MediaReadFacade {

    /** 仅返回已公开衍生图；无 public_key 的资产直接省略。 */
    Map<String, Pic> publicPics(Collection<String> mediaIds);

    /** 仅编辑/管理员可用；返回短期私有预览地址，不返回公开 CDN 地址。 */
    Map<String, Pic> editorPreviews(CurrentActor actor, Collection<String> mediaIds);
}


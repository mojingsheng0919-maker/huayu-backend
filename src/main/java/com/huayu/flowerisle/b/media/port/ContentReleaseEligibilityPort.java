package com.huayu.flowerisle.b.media.port;

import com.huayu.flowerisle.b.media.api.ContentKind;

/** 发布任务执行前验证目标资料/作品是否仍是该公开版本；迟到事件必须直接结束。 */
public interface ContentReleaseEligibilityPort {

    boolean isPublicAtRevision(ContentKind kind, String targetId, long revision);
}


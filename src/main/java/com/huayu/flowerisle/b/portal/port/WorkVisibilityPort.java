package com.huayu.flowerisle.b.portal.port;

/** C 在媒体发布任务执行前再次核对作品 revision 是否仍为当前公开版本。 */
public interface WorkVisibilityPort {

    boolean isPublicAtRevision(String workId, long revision);
}


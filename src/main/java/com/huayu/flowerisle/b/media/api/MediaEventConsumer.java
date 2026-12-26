package com.huayu.flowerisle.b.media.api;

/** A/C 的模块内事件入口；不是 HTTP Controller。 */
public interface MediaEventConsumer {

    ContentEventAck onMediaRelease(ContentEvent event);

    ContentEventAck onContentHidden(ContentEvent event);
}


package com.huayu.flowerisle.b.media.api;

public record ContentEventAck(String eventId, boolean accepted, boolean duplicate) {}


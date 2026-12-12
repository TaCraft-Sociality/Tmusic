package com.tcs.tmusic.core.api;

public interface JsonParsable<T extends JsonParsable<?>> {

    JsonParser<T> getJsonParser();
}

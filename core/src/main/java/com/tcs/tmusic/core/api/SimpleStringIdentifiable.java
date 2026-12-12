package com.tcs.tmusic.core.api;

public interface SimpleStringIdentifiable {

    default String asString() {
        return this.toString().toLowerCase();
    }
}

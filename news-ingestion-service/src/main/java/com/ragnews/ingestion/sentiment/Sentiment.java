package com.ragnews.ingestion.sentiment;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Whether an article is good news, bad news or neither. */
public enum Sentiment {
    @JsonProperty("positive") POSITIVE,
    @JsonProperty("negative") NEGATIVE,
    @JsonProperty("neutral") NEUTRAL
}

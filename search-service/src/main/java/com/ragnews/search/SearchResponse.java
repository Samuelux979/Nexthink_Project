package com.ragnews.search;

import java.util.List;

/** One page of results. The total counts the results of all the pages. */
public record SearchResponse(List<SearchResult> results, int page, int size, long total) {
}

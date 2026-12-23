package com.ragnews.ingestion.storage;

import com.ragnews.ingestion.model.RejectedArticle;
import java.util.List;

public record SaveResult(int created, int updated, List<RejectedArticle> rejected) {
}

package com.ragnews.ingestion.parser;

import com.ragnews.ingestion.model.Article;
import com.ragnews.ingestion.model.RejectedArticle;
import java.util.List;

public record ParsedArticles(List<Article> accepted, List<RejectedArticle> rejected) {
}

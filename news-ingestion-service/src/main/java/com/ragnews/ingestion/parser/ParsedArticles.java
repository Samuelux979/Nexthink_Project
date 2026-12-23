package com.ragnews.ingestion.parser;

import com.ragnews.ingestion.Article;
import com.ragnews.ingestion.RejectedArticle;
import java.util.List;

public record ParsedArticles(List<Article> accepted, List<RejectedArticle> rejected) {
}

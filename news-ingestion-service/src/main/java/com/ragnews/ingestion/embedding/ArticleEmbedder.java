package com.ragnews.ingestion.embedding;

import com.ragnews.common.NewsEmbedder;
import com.ragnews.ingestion.model.Article;
import org.springframework.stereotype.Component;

@Component
public class ArticleEmbedder {

    private final NewsEmbedder newsEmbedder;

    public ArticleEmbedder(NewsEmbedder newsEmbedder) {
        this.newsEmbedder = newsEmbedder;
    }

    public float[] embed(Article article) {
        return newsEmbedder.embed(article.title() + "\n" + article.content());
    }
}

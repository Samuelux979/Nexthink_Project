package com.ragnews.common;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.bgesmallenv15.BgeSmallEnV15EmbeddingModel;

/**
 * Articles and search queries must be embedded with the same model, otherwise
 * their vectors are not comparable. Both services use this class for that reason.
 */
public class NewsEmbedder {

    public static final String MODEL_NAME = "bge-small-en-v1.5";
    public static final int DIMENSION = 384;

    private final EmbeddingModel model = new BgeSmallEnV15EmbeddingModel();

    public float[] embed(String text) {
        return model.embed(text).content().vector();
    }
}

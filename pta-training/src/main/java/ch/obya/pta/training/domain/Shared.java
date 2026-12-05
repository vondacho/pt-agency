package ch.obya.pta.training.domain;

/** An exercise as another business shares it: the exercise and the business whose it is. */
public record Shared(Exercise exercise, String owner) {
}

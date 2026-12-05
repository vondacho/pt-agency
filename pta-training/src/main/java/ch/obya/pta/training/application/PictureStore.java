package ch.obya.pta.training.application;

import java.util.UUID;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.training.domain.Picture;

/** The pictures of the current business's exercises, stored with them. */
public interface PictureStore {

    record Content(Picture picture, byte[] bytes) {
    }

    Uni<Void> put(UUID exercise, Picture picture, byte[] bytes);

    /** {@code null} when unknown. */
    Uni<Content> get(UUID exercise, String name);

    Uni<Void> remove(UUID exercise, String name);

    Uni<Void> removeAll(UUID exercise);
}

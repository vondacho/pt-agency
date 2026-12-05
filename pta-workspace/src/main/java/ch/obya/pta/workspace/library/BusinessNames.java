package ch.obya.pta.workspace.library;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import io.smallrye.mutiny.Uni;

import ch.obya.pta.workspace.agenda.Coach;

/** Names the businesses exercises come from: {@code owner} and {@code copiedFrom} (slugs) get their names alongside. */
@RequestScoped
public class BusinessNames {

    @Inject
    Coach coach;

    public Uni<List<Map<String, Object>>> named(List<Map<String, Object>> exercises) {
        var slugs = exercises.stream().flatMap(e -> Stream.of(e.get("owner"), e.get("copiedFrom")))
                .filter(Objects::nonNull).map(Object::toString).distinct().toList();
        if (slugs.isEmpty()) return Uni.createFrom().item(exercises);
        return Uni.join().all(slugs.stream().map(coach::business).toList()).andFailFast().map(businesses -> {
            var names = new HashMap<String, String>();
            businesses.forEach(b -> names.put(b.id(), b.name()));
            return exercises.stream().map(e -> {
                var named = new HashMap<>(e);
                if (e.get("owner") != null) named.put("ownerName", names.get(e.get("owner").toString()));
                if (e.get("copiedFrom") != null) named.put("copiedFromName", names.get(e.get("copiedFrom").toString()));
                return (Map<String, Object>) named;
            }).toList();
        });
    }

    public Uni<Map<String, Object>> named(Map<String, Object> exercise) {
        return named(List.of(exercise)).map(l -> l.get(0));
    }
}
